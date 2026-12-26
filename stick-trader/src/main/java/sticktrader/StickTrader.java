package sticktrader;

import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.HashedStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.phys.EntityHitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sticktrader.CraftPlanner.Kind;
import sticktrader.CraftPlanner.Slot;
import sticktrader.CraftPlanner.Step;

/**
 * Crafts logs into sticks in the 2x2 grid while no screen is open, then sells them the moment a
 * fletcher's trades open. If the wood outlasts the free slots, it closes the trades, crafts another
 * load and opens the same fletcher again until they are sold out. It can also open every fletcher
 * that the player walks past.
 */
public final class StickTrader implements ClientModInitializer {
	static final Logger LOGGER = LoggerFactory.getLogger("sticktrader");

	/** Other mods can set this in Fabric's object share to stop the crafting for a moment. */
	private static final String PAUSE_KEY = "sticktrader:pause";
	/** True while a craft or a villager is on its way, so other mods can wait before they open anything. */
	private static final String BUSY_KEY = "sticktrader:busy";
	/** Whether it is switched on where the player is. */
	private static final String ON_KEY = "sticktrader:on";
	/** Other mods can set the most sticks to give for an emerald for a while. The player's own limit still counts. */
	private static final String LIMIT_KEY = "sticktrader:limit";
	/** Other mods can set how many sticks are enough to carry. The rest stays wood, which takes an eighth of the room. */
	private static final String ENOUGH_KEY = "sticktrader:enough";
	/** Why the villager that was opened last got no sticks, or an empty text. */
	private static final String PROBLEM_KEY = "sticktrader:problem";

	private static final int PAYMENT_SLOT = 0;
	private static final int TRADE_RESULT_SLOT = 2;
	// A 2x2 grid has no room for the stick recipe except straight down one column.
	private static final int GRID_TOP = InventoryMenu.CRAFT_SLOT_START;
	private static final int GRID_BOTTOM = InventoryMenu.CRAFT_SLOT_START + 2;
	private static final int LEFT_CLICK = 0;
	private static final int RIGHT_CLICK = 1;

	private static final int CRAFT_TIMEOUT_TICKS = 60;
	private static final int OPEN_TIMEOUT_TICKS = 20;
	private static final int FIRST_RETRY_TICKS = 5;
	private static final int RETRY_TICKS = 100;

	/** A villager restocks at most twice a day, with at least this long in between. */
	private static final int RESTOCK_TICKS = 2400;
	/** How long to leave a villager alone that did not open its trades, because it sleeps or trades with someone else. */
	private static final int BUSY_TICKS = 100;
	private static final int USUAL_PRICE = 32;
	/** Enough sticks for one fletcher at the usual price. */
	private static final int FULL_LOAD = 512;

	private final PacketBudget budget = new PacketBudget();
	private final KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("sticktrader", "main"));
	private final KeyMapping toggleKey = new KeyMapping("key.sticktrader.toggle", InputConstants.KEY_H, category);
	private final KeyMapping walkKey = new KeyMapping("key.sticktrader.walk", InputConstants.KEY_I, category);
	private Config config;
	/** The server that the player is on, or null in the menus. */
	private String server;

	/** A craft already sent to the server, finished once {@code output} reaches {@code target}. */
	private record PendingCraft(Kind output, int target) {}

	/** So long the server may take to say what is really in the bag. */
	private static final int RECOUNT_TIMEOUT_TICKS = 100;

	/** The number of the inventory's contents before the server was asked for them, or -1 when it was not. */
	private int recountFrom = -1;
	private int recountTicks;

	private PendingCraft pending;
	private int pendingTicks;
	private int craftPause;
	private boolean lastCraftFailed;

	private Entity villager;
	private boolean sneakClicked;
	/** Trades left alone: wrong villager, sneak-clicked, or nothing to sell. */
	private MerchantMenu skippedMenu;
	private boolean reopenVillager;
	private int sticksToReopen;

	/** This visit was started by walking past, so the trades close again whatever happens. */
	private boolean passing;
	/** Until when to leave a villager alone while walking past, in game time. */
	private final Map<UUID, Long> resting = new HashMap<>();
	private final Map<UUID, Integer> prices = new HashMap<>();

	private int soldHere;
	private int soldTotal;

	@Override
	public void onInitializeClient() {
		config = Config.load();
		KeyMappingHelper.registerKeyMapping(toggleKey);
		KeyMappingHelper.registerKeyMapping(walkKey);
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			// In singleplayer this also fires on the server thread.
			if (level.isClientSide()) onVillagerClicked(entity, player.isShiftKeyDown());
			return InteractionResult.PASS;
		});
	}

	private static void share(String key, Object value) {
		FabricLoader.getInstance().getObjectShare().put(key, value);
	}

	private void onVillagerClicked(Entity entity, boolean sneaking) {
		soldHere = 0;
		share(PROBLEM_KEY, "");
		villager = entity;
		sneakClicked = sneaking;
		passing = false;
		reopenVillager = false;
		// Once the server opens the trades it ignores clicks in the crafting grid.
		if (entity instanceof AbstractVillager) craftPause = OPEN_TIMEOUT_TICKS;
	}

	private void tick(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null) {
			pending = null;
			recountFrom = -1;
			villager = null;
			skippedMenu = null;
			reopenVillager = false;
			soldTotal = 0;
			server = null;
			resting.clear();
			prices.clear();
			return;
		}
		if (server == null) joined(client, player);
		while (toggleKey.consumeClick()) toggle(player);
		while (walkKey.consumeClick()) toggleWalkPast(player);
		budget.refill(Math.max(1, config.packetsPerSecond));
		share(ON_KEY, config.isOn(server));
		if (!config.isOn(server) || player.isSpectator() || !player.isAlive()) {
			share(BUSY_KEY, false);
			return;
		}

		if (player.containerMenu instanceof MerchantMenu menu) {
			trade(client, player, menu);
		} else if (client.gui.screen() == null && player.containerMenu == player.inventoryMenu) {
			craft(client, player);
		}
		share(BUSY_KEY, pending != null || craftPause > 0 || reopenVillager || recountFrom >= 0);
	}

	private void joined(Minecraft client, LocalPlayer player) {
		server = client.getCurrentServer() == null ? "singleplayer" : Config.host(client.getCurrentServer().ip);
		if (Config.isStrict(server) && !config.isOn(server)) {
			player.sendSystemMessage(Component.literal("Stick Trader is off here, because " + server + " does not allow mods that click for you. "
					+ toggleKey.getTranslatedKeyMessage().getString() + " switches it on anyway."));
		}
	}

	private void toggle(LocalPlayer player) {
		boolean enable = !config.isOn(server);
		config = Config.load();
		config.servers.put(server, enable);
		config.save();
		say(player, enable ? "on" : "off");
	}

	private void toggleWalkPast(LocalPlayer player) {
		config.walkPast = !config.walkPast;
		config.save();
		resting.clear();
		say(player, !config.walkPast ? "click a fletcher to sell" : config.isOn(server) ? "sells to every fletcher you walk past" : "walk-past is on, but the mod is off here");
	}

	// Trading

	private void trade(Minecraft client, LocalPlayer player, MerchantMenu menu) {
		// The server answers in order, so by the time trades open the last craft has landed.
		pending = null;
		recountFrom = -1;
		craftPause = 0;
		MerchantOffers offers = menu.getOffers();
		// The offers arrive just after the screen opens.
		if (menu == skippedMenu || offers.isEmpty()) return;
		int index = stickOffer(offers);
		if (index < 0 || sneakClicked) {
			leave(player, menu, RESTOCK_TICKS);
			return;
		}
		if (hasSpecialStick(player)) {
			skip(player, menu, "nothing sold, a named or custom stick would be sold too");
			return;
		}

		if (hasLockedStick(player)) {
			skip(player, menu, "nothing sold, the villager would take the sticks that you locked");
			return;
		}

		MerchantOffer offer = offers.get(index);
		int price = offer.getCostA().getCount();
		if (villager != null) prices.put(villager.getUUID(), price);
		int soldBefore = soldHere;
		if (!menu.getSlot(PAYMENT_SLOT).hasItem() && wants(offer)) {
			int trades = Math.min(tradeLimit(offer) - offer.getUses(), count(player, Kind.STICK) / price);
			if (trades > 0 && !CraftPlanner.hasRoom(slots(player), trades, price)) {
				skip(player, menu, "no room for emeralds, empty a slot");
				return;
			}
		}
		while (wants(offer) && plainSticks(menu.getSlot(PAYMENT_SLOT).getItem()) + count(player, Kind.STICK) >= price) {
			if (!budget.ready()) return;
			int usesBefore = offer.getUses();
			if (canTakeBack(player, menu)) {
				menu.setSelectionHint(index);
				menu.tryMoveItems(index);
				player.connection.send(new ServerboundSelectTradePacket(index));
				budget.spend();
			} else {
				topUp(client, player, menu);
			}
			// Repeats the trade for as long as the 64 sticks in the payment slot last.
			click(client, player, menu, TRADE_RESULT_SLOT, LEFT_CLICK, ContainerInput.QUICK_MOVE);
			int sold = offer.getUses() - usesBefore;
			if (sold == 0) {
				takeBack(client, player, menu);
				skip(player, menu, "no room for emeralds, empty a slot");
				return;
			}
			soldHere += sold;
			soldTotal += sold;
		}
		takeBack(client, player, menu);

		boolean canCraftMore = CraftPlanner.next(slots(player)) != null;
		boolean hasWood = canCraftMore || count(player, Kind.LOG) > 0;
		if (soldHere == soldBefore && !hasWood && count(player, Kind.STICK) < price) {
			// Nothing to sell, so this is an ordinary visit.
			leave(player, menu, RESTOCK_TICKS);
			return;
		}
		if (wants(offer) && !canCraftMore && hasWood && soldHere == soldBefore) {
			skip(player, menu, "no room for sticks, leave about 9 slots empty");
			return;
		}

		if (!wants(offer)) rest(player, RESTOCK_TICKS);
		reopenVillager = wants(offer) && canCraftMore;
		sticksToReopen = (tradeLimit(offer) - offer.getUses()) * price;
		if (soldHere > 0) {
			say(player, "+" + soldHere + " emeralds (" + soldTotal + " total)");
		} else if (!wants(offer)) {
			say(player, offer.isOutOfStock() ? "sold out" : "skipped at " + price + " sticks");
		}
		player.closeContainer();
		if (soldHere > soldBefore) recount(player);
	}

	/**
	 * Has the server send what is really in the bag. Trades show their result at once, also one that the server then
	 * does not do, and nothing corrects that after the trades have closed.
	 */
	private void recount(LocalPlayer player) {
		InventoryMenu menu = player.inventoryMenu;
		// A click outside with an empty hand does nothing, and an old state number makes the server send everything.
		if (!menu.getCarried().isEmpty()) return;
		recountFrom = menu.getStateId();
		recountTicks = 0;
		player.connection.send(new ServerboundContainerClickPacket(menu.containerId, recountFrom + 10_000 & 0x7FFF, (short) AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, (byte) LEFT_CLICK,
				ContainerInput.PICKUP, Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
		budget.spend();
	}

	private void takeBack(Minecraft client, LocalPlayer player, MerchantMenu menu) {
		if (menu.getSlot(PAYMENT_SLOT).hasItem()) click(client, player, menu, PAYMENT_SLOT, LEFT_CLICK, ContainerInput.QUICK_MOVE);
	}

	/** Whether what is left in the payment slot has a place in the bag. The first emerald may have taken the last one. */
	private static boolean canTakeBack(LocalPlayer player, MerchantMenu menu) {
		int left = menu.getSlot(PAYMENT_SLOT).getItem().getCount();
		if (left == 0 || player.getInventory().getFreeSlot() >= 0) return true;
		return slots(player).stream().filter(slot -> slot.kind() == Kind.STICK).mapToInt(slot -> CraftPlanner.STACK - slot.count()).sum() >= left;
	}

	/** Fills the payment slot up from another stack, which makes room for what is left over in the end. */
	private void topUp(Minecraft client, LocalPlayer player, MerchantMenu menu) {
		for (int slot = TRADE_RESULT_SLOT + 1; slot < menu.slots.size(); slot++) {
			if (plainSticks(menu.getSlot(slot).getItem()) == 0) continue;
			click(client, player, menu, slot, LEFT_CLICK, ContainerInput.PICKUP);
			click(client, player, menu, PAYMENT_SLOT, LEFT_CLICK, ContainerInput.PICKUP);
			if (!menu.getCarried().isEmpty()) click(client, player, menu, slot, LEFT_CLICK, ContainerInput.PICKUP);
			return;
		}
	}

	private static int stickOffer(MerchantOffers offers) {
		for (int i = 0; i < offers.size(); i++) {
			MerchantOffer offer = offers.get(i);
			if (offer.getCostA().is(Items.STICK) && offer.getCostB().isEmpty() && offer.getResult().is(Items.EMERALD)) return i;
		}
		return -1;
	}

	private boolean wants(MerchantOffer offer) {
		return !offer.isOutOfStock() && offer.getUses() < tradeLimit(offer)
				&& offer.getCostA().getCount() <= Math.min(config.maxSticksPerEmerald, FabricLoader.getInstance().getObjectShare().get(LIMIT_KEY) instanceof Integer limit ? limit : Integer.MAX_VALUE);
	}

	private int tradeLimit(MerchantOffer offer) {
		return config.maxTradesPerRestock > 0 ? Math.min(config.maxTradesPerRestock, offer.getMaxUses()) : offer.getMaxUses();
	}

	private void skip(LocalPlayer player, MerchantMenu menu, String reason) {
		leave(player, menu, BUSY_TICKS);
		share(PROBLEM_KEY, reason);
		say(player, reason);
	}

	/** Leaves the trades to the player, or closes them if nobody asked for them. */
	private void leave(LocalPlayer player, MerchantMenu menu, int restTicks) {
		skippedMenu = menu;
		if (!passing) return;
		rest(player, restTicks);
		player.closeContainer();
	}

	private void rest(LocalPlayer player, int ticks) {
		if (villager != null) resting.put(villager.getUUID(), player.level().getGameTime() + ticks);
	}

	/** The nearest fletcher in reach that may still buy, or null. */
	private Villager passedFletcher(LocalPlayer player) {
		long now = player.level().getGameTime();
		int sticks = count(player, Kind.STICK);
		return player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(player.entityInteractionRange()), near ->
				near.isAlive() && !near.isBaby() && !near.isSleeping() && near.getVillagerData().profession().is(VillagerProfession.FLETCHER)
						&& resting.getOrDefault(near.getUUID(), 0L) <= now && sticks >= prices.getOrDefault(near.getUUID(), USUAL_PRICE)
						&& player.isWithinEntityInteractionRange(near, 0) && player.hasLineOfSight(near))
				.stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
	}

	// Crafting

	private void craft(Minecraft client, LocalPlayer player) {
		InventoryMenu menu = player.inventoryMenu;
		// A craft in between would be undone by the answer.
		if (recountFrom >= 0) {
			if (menu.getStateId() == recountFrom && ++recountTicks < RECOUNT_TIMEOUT_TICKS) return;
			recountFrom = -1;
		}
		boolean clear = menu.getCarried().isEmpty() && menu.getInputGridSlots().stream().noneMatch(slot -> slot.hasItem());
		if (pending != null) {
			boolean done = clear && count(player, pending.output()) >= pending.target();
			if (!done && ++pendingTicks < CRAFT_TIMEOUT_TICKS) return;
			if (done) lastCraftFailed = false;
			pending = null;
		}
		if (craftPause > 0) {
			craftPause--;
			return;
		}
		// Another mod is using the crafting grid or opening containers. What was already on its way still ends above.
		if (Boolean.TRUE.equals(FabricLoader.getInstance().getObjectShare().get(PAUSE_KEY))) return;
		if (!clear) {
			// The server ignored a craft, usually because a chest or other screen opened first.
			// Put everything back and try again, but give up for a while if it keeps happening.
			putBack(client, player, menu);
			craftPause = lastCraftFailed ? RETRY_TICKS : FIRST_RETRY_TICKS;
			lastCraftFailed = true;
			return;
		}
		if (!budget.ready()) return;

		boolean enough = FabricLoader.getInstance().getObjectShare().get(ENOUGH_KEY) instanceof Integer most && count(player, Kind.STICK) >= most;
		Step step = enough ? null : CraftPlanner.next(slots(player));
		if (reopenVillager && (step == null || count(player, Kind.STICK) >= sticksToReopen)) {
			reopen(client, player);
			return;
		}
		if (config.walkPast && !reopenVillager && !hasSpecialStick(player) && (step == null || count(player, Kind.STICK) >= FULL_LOAD)) {
			Villager passed = passedFletcher(player);
			if (passed != null) {
				interact(client, player, passed);
				passing = true;
				// Until the trades open. If they do not, it goes on to the next one.
				rest(player, BUSY_TICKS);
				return;
			}
		}
		if (step != null && (reopenVillager || nearFletcher(player))) run(client, player, menu, step);
	}

	/**
	 * Sends one whole craft without waiting for the server to show the result, which saves a round
	 * trip. The client shows the logs in the grid until the server's answer arrives.
	 */
	private void run(Minecraft client, LocalPlayer player, InventoryMenu menu, Step step) {
		switch (step) {
			case Step.Planks planks -> {
				int from = menuSlot(planks.from());
				int leftOver = menu.getSlot(from).getItem().getCount() - planks.logs();
				click(client, player, menu, from, LEFT_CLICK, ContainerInput.PICKUP);
				// Count out whichever part is smaller, one right-click each.
				if (planks.logs() < leftOver) {
					rightClick(client, player, menu, GRID_TOP, planks.logs());
					click(client, player, menu, from, LEFT_CLICK, ContainerInput.PICKUP);
				} else {
					rightClick(client, player, menu, from, leftOver);
					click(client, player, menu, GRID_TOP, LEFT_CLICK, ContainerInput.PICKUP);
				}
				expect(player, Kind.PLANK, planks.logs() * CraftPlanner.PLANKS_PER_LOG);
			}
			case Step.Sticks sticks -> {
				int from = menuSlot(sticks.from());
				int count = menu.getSlot(from).getItem().getCount();
				click(client, player, menu, from, LEFT_CLICK, ContainerInput.PICKUP);
				if (sticks.crafts() == count / 2) {
					drag(client, player, menu, GRID_TOP, GRID_BOTTOM);
				} else {
					rightClick(client, player, menu, GRID_TOP, sticks.crafts());
					rightClick(client, player, menu, GRID_BOTTOM, sticks.crafts());
				}
				if (!menu.getCarried().isEmpty()) click(client, player, menu, from, LEFT_CLICK, ContainerInput.PICKUP);
				expect(player, Kind.STICK, sticks.crafts() * CraftPlanner.STICKS_PER_CRAFT);
			}
			case Step.SticksFromPair pair -> {
				click(client, player, menu, menuSlot(pair.first()), LEFT_CLICK, ContainerInput.PICKUP);
				click(client, player, menu, GRID_TOP, LEFT_CLICK, ContainerInput.PICKUP);
				click(client, player, menu, menuSlot(pair.second()), LEFT_CLICK, ContainerInput.PICKUP);
				click(client, player, menu, GRID_BOTTOM, LEFT_CLICK, ContainerInput.PICKUP);
				expect(player, Kind.STICK, pair.crafts() * CraftPlanner.STICKS_PER_CRAFT);
			}
		}
		click(client, player, menu, InventoryMenu.RESULT_SLOT, LEFT_CLICK, ContainerInput.QUICK_MOVE);
	}

	private void expect(LocalPlayer player, Kind output, int amount) {
		pending = new PendingCraft(output, count(player, output) + amount);
		pendingTicks = 0;
	}

	private void putBack(Minecraft client, LocalPlayer player, InventoryMenu menu) {
		if (!menu.getCarried().isEmpty()) {
			int empty = player.getInventory().getFreeSlot();
			if (empty >= 0) click(client, player, menu, menuSlot(empty), LEFT_CLICK, ContainerInput.PICKUP);
		}
		for (int slot = InventoryMenu.CRAFT_SLOT_START; slot < InventoryMenu.CRAFT_SLOT_END; slot++) {
			if (menu.getSlot(slot).hasItem()) click(client, player, menu, slot, LEFT_CLICK, ContainerInput.QUICK_MOVE);
		}
	}

	private void reopen(Minecraft client, LocalPlayer player) {
		reopenVillager = false;
		if (villager == null || !villager.isAlive() || !player.isWithinEntityInteractionRange(villager, 0)) return;
		int soldSoFar = soldHere;
		boolean wasPassing = passing;
		interact(client, player, villager);
		// This continues the same visit.
		soldHere = soldSoFar;
		passing = wasPassing;
	}

	private void interact(Minecraft client, LocalPlayer player, Entity entity) {
		client.gameMode.interact(player, entity, new EntityHitResult(entity), InteractionHand.MAIN_HAND);
		budget.spend();
		// Fabric only reports the player's own clicks.
		onVillagerClicked(entity, false);
	}

	private boolean nearFletcher(LocalPlayer player) {
		if (config.convertRange <= 0) return true;
		return !player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(config.convertRange),
				near -> near.getVillagerData().profession().is(VillagerProfession.FLETCHER)).isEmpty();
	}

	// Clicks and slots

	private void click(Minecraft client, LocalPlayer player, AbstractContainerMenu menu, int slot, int button, ContainerInput input) {
		client.gameMode.handleContainerInput(menu.containerId, slot, button, input, player);
		budget.spend();
	}

	private void rightClick(Minecraft client, LocalPlayer player, AbstractContainerMenu menu, int slot, int times) {
		for (int i = 0; i < times; i++) click(client, player, menu, slot, RIGHT_CLICK, ContainerInput.PICKUP);
	}

	/** Splits the carried stack evenly between slots, like dragging with the left button held. */
	private void drag(Minecraft client, LocalPlayer player, AbstractContainerMenu menu, int... slots) {
		int type = AbstractContainerMenu.QUICKCRAFT_TYPE_CHARITABLE;
		int start = AbstractContainerMenu.getQuickcraftMask(AbstractContainerMenu.QUICKCRAFT_HEADER_START, type);
		int add = AbstractContainerMenu.getQuickcraftMask(AbstractContainerMenu.QUICKCRAFT_HEADER_CONTINUE, type);
		int end = AbstractContainerMenu.getQuickcraftMask(AbstractContainerMenu.QUICKCRAFT_HEADER_END, type);
		click(client, player, menu, AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, start, ContainerInput.QUICK_CRAFT);
		for (int slot : slots) click(client, player, menu, slot, add, ContainerInput.QUICK_CRAFT);
		click(client, player, menu, AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, end, ContainerInput.QUICK_CRAFT);
	}

	/** Inventory slots 0 to 8 are the hotbar, which the inventory menu puts last. */
	private static int menuSlot(int inventorySlot) {
		return inventorySlot < 9 ? InventoryMenu.USE_ROW_SLOT_START + inventorySlot : inventorySlot;
	}

	private static List<Slot> slots(LocalPlayer player) {
		List<ItemStack> items = player.getInventory().getNonEquipmentItems();
		return IntStream.range(0, items.size()).mapToObj(slot -> new Slot(!items.get(slot).isEmpty() && isLocked(slot) ? Kind.OTHER : kind(items.get(slot)), items.get(slot).getCount())).toList();
	}

	/** Slots that the player locked in Kit Tracker or Sanadian HUD. */
	private static boolean isLocked(int slot) {
		return Stream.of("kittracker:locked", "sanadianhud:locked").anyMatch(name -> FabricLoader.getInstance().getObjectShare().get(name) instanceof IntPredicate locked && locked.test(slot));
	}

	private static boolean hasLockedStick(LocalPlayer player) {
		List<ItemStack> items = player.getInventory().getNonEquipmentItems();
		return IntStream.range(0, items.size()).anyMatch(slot -> items.get(slot).is(Items.STICK) && isLocked(slot));
	}

	private static Kind kind(ItemStack stack) {
		if (stack.isEmpty()) return Kind.EMPTY;
		// Named or custom items are somebody's keepsake or a server's special item.
		if (!stack.getComponentsPatch().isEmpty()) return Kind.OTHER;
		if (stack.is(ItemTags.LOGS)) return Kind.LOG;
		if (stack.is(ItemTags.PLANKS)) return Kind.PLANK;
		if (stack.is(Items.EMERALD)) return Kind.EMERALD;
		return stack.is(Items.STICK) ? Kind.STICK : Kind.OTHER;
	}

	private static int plainSticks(ItemStack stack) {
		return kind(stack) == Kind.STICK ? stack.getCount() : 0;
	}

	private static int count(LocalPlayer player, Kind kind) {
		return slots(player).stream().filter(slot -> slot.kind() == kind).mapToInt(Slot::count).sum();
	}

	private static boolean hasSpecialStick(LocalPlayer player) {
		return player.getInventory().getNonEquipmentItems().stream().anyMatch(stack -> stack.is(Items.STICK) && !stack.getComponentsPatch().isEmpty());
	}

	private static void say(LocalPlayer player, String message) {
		player.sendOverlayMessage(Component.literal("Stick Trader: " + message));
	}
}
