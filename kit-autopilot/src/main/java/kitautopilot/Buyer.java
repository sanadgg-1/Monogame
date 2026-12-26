package kitautopilot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import kittracker.Offer;
import kittracker.Trader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.EntityHitResult;

/** Does the trades the plan asks for as soon as a villager's trades open, then closes them. */
final class Buyer {
	private static final String NAME = "Kit Buyer";
	private static final int RESULT_SLOT = 2;
	private static final int CRAFT_TIMEOUT = 60;
	private static final int EMERALDS_PER_BLOCK = 9;
	/** Stick Trader sells every stick by itself and closes the fletcher when it is done. */
	private static final boolean STICK_TRADER = FabricLoader.getInstance().isModLoaded("sticktrader");

	private final Config config;
	private final Clicks clicks;
	private final Roller roller;

	/** How long to leave a villager alone after a visit. Its restock time is known from its trades. */
	private static final int REST_TICKS = 200;
	private static final int OPEN_TIMEOUT = 20;
	private static final int LOOK_TICKS = 4;
	private static final int CLOSE_TICKS = 20;
	private static final String STICK_TRADER_BUSY = "sticktrader:busy";

	/** The visit was started by walking past, so the trades close again whatever happens. */
	private boolean passing;
	/** Ticks left for the trades to open. */
	private int openingFor;
	private int sinceLook;
	/** Until when to leave a villager alone, in game time. */
	private final Map<UUID, Long> resting = new HashMap<>();

	private Entity villager;
	private boolean sneaking;
	private MerchantMenu menu;
	private MerchantMenu finished;

	/** Trades still to do, in this order, with how often. */
	private final List<Integer> order = new ArrayList<>();
	private final Map<Integer, Integer> left = new LinkedHashMap<>();
	private boolean loaded;
	private boolean reloaded;
	private final Map<String, Integer> traded = new LinkedHashMap<>();
	private final List<String> problems = new ArrayList<>();
	private int emeraldsShort;

	/** Whether it is breaking up emerald blocks before going back to the villager. */
	private boolean crafting;
	private int blocksToBreak;
	/** How many emeralds there will be once the server has done the craft, or 0 when none is on its way. */
	private int emeraldsExpected;
	private int waited;
	/** Whether the server still has to say what is really in the bag. */
	private boolean recounting;

	Buyer(Config config, Clicks clicks, Roller roller) {
		this.config = config;
		this.clicks = clicks;
		this.roller = roller;
	}

	void clicked(Entity entity, boolean sneaking) {
		if (!(entity instanceof AbstractVillager)) return;
		villager = entity;
		this.sneaking = sneaking;
		passing = false;
		crafting = false;
		traded.clear();
	}

	/** True while it is on its way to a villager or in the crafting grid, where Stick Trader would get in the way. */
	boolean isBusy() {
		if (recounting && clicks.ready()) recounting = false;
		return crafting || openingFor > 0 || recounting;
	}

	/** Whether it still trades here, or will come back in a moment. */
	boolean isWorking(LocalPlayer player) {
		return isBusy() || player.containerMenu instanceof MerchantMenu open && open != finished;
	}

	/** Opens the nearest villager in reach that has a trade for the plan, or whose trades are not known yet. */
	void walkPast(Minecraft client, LocalPlayer player) {
		if (openingFor > 0) openingFor--;
		if (!config.walkPast || !config.buyer || crafting || openingFor > 0 || client.gui.screen() != null || player.containerMenu != player.inventoryMenu || !clicks.ready()
				|| Boolean.TRUE.equals(FabricLoader.getInstance().getObjectShare().get(STICK_TRADER_BUSY)) || ++sinceLook < LOOK_TICKS) return;
		sinceLook = 0;
		long now = player.level().getGameTime();
		List<Villager> near = player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(player.entityInteractionRange()), any ->
				any.isAlive() && !any.isBaby() && !any.isSleeping() && resting.getOrDefault(any.getUUID(), 0L) <= now
						&& player.isWithinEntityInteractionRange(any, 0) && player.hasLineOfSight(any));
		if (near.isEmpty()) return;
		KitAutopilot.tracker().refresh();
		Villager next = near.stream().filter(any -> isUseful(player, any)).min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
		if (next == null) return;
		KitAutopilot.tracker().expectTrades(next);
		client.gameMode.interact(player, next, new EntityHitResult(next), InteractionHand.MAIN_HAND);
		clicks.spend();
		clicked(next, false);
		passing = true;
		openingFor = OPEN_TIMEOUT;
		resting.put(next.getUUID(), now + REST_TICKS);
	}

	private boolean isUseful(LocalPlayer player, Villager villager) {
		var profession = villager.getVillagerData().profession();
		if (profession.is(VillagerProfession.NONE) || profession.is(VillagerProfession.NITWIT)) return false;
		Trader known = KitAutopilot.tracker().traders().get(villager.getUUID());
		// One look is enough to know what an unknown villager offers.
		if (known == null || villager.getVillagerData().level() > known.level) return true;
		List<Slot> carried = Slots.carried(player.inventoryMenu);
		return known.offers.stream().anyMatch(offer -> timesWanted(offer) > 0 && !known.soldOut(offer) && canPay(carried, offer)
				&& (offer.paysEmeralds() ? !STICK_TRADER || !offer.cost().is(Items.STICK) : !isTooDear(offer)));
	}

	private static int timesWanted(Offer offer) {
		return KitAutopilot.onlyTrades != null && !KitAutopilot.onlyTrades.test(offer) ? 0 : KitAutopilot.tracker().timesWanted(offer);
	}

	private boolean isTooDear(Offer offer) {
		return Config.isTooDear((double) offer.cost().getCount() / offer.gives().getCount(), config.buyLimit);
	}

	private static boolean canPay(List<Slot> carried, Offer offer) {
		int emeralds = Slots.count(carried, stack -> stack.is(Items.EMERALD)) + EMERALDS_PER_BLOCK * Slots.count(carried, stack -> stack.is(Items.EMERALD_BLOCK));
		int cost = offer.cost().is(Items.EMERALD) ? emeralds : Slots.count(carried, stack -> stack.is(offer.cost().getItem()));
		return cost >= offer.cost().getCount() && (offer.extra().isEmpty() || Slots.count(carried, stack -> stack.is(offer.extra().getItem())) >= offer.extra().getCount());
	}

	void stop() {
		openingFor = 0;
		recounting = false;
		resting.clear();
		menu = null;
		finished = null;
		villager = null;
		crafting = false;
	}

	void tick(Minecraft client, LocalPlayer player) {
		if (crafting && player.containerMenu == player.inventoryMenu && client.gui.screen() == null) {
			breakBlocks(client, player);
			return;
		}
		if (!(player.containerMenu instanceof MerchantMenu open) || open.getOffers().isEmpty()) return;
		if (open == finished) {
			// Stick Trader may still be selling here. It closes the trades when it is done.
			if (passing && ++waited > CLOSE_TICKS) player.closeContainer();
			return;
		}
		openingFor = 0;
		if (open != menu) {
			// These trades may be gone in a moment. When the roller stops on good ones, they are bought.
			if (roller.isRolling()) return;
			menu = open;
			if (!config.buyer || sneaking || !plan(open)) {
				finish(open);
				if (passing && !leaveToStickTrader()) player.closeContainer();
				return;
			}
		}
		if (trade(player)) finish(player);
	}

	/** Works out what to do here. False when the plan wants nothing from this villager. */
	private boolean plan(MerchantMenu menu) {
		KitAutopilot.tracker().refresh();
		order.clear();
		left.clear();
		problems.clear();
		loaded = false;
		reloaded = false;
		emeraldsShort = 0;
		Set<String> seen = new HashSet<>();
		List<Integer> buys = new ArrayList<>();
		for (int i = 0; i < menu.getOffers().size(); i++) {
			Offer offer = Offer.of(menu.getOffers().get(i));
			int times = timesWanted(offer);
			if (times == 0 || offer.paysEmeralds() && STICK_TRADER && offer.cost().is(Items.STICK)) continue;
			String key = Offer.key(offer.paysEmeralds() ? offer.cost() : offer.gives());
			if (!seen.add(key)) continue;
			if (!offer.paysEmeralds() && isTooDear(offer)) {
				problems.add(KitAutopilot.name(key) + " costs " + offer.cost().getCount() + ", over your limit of " + config.buyLimit);
				continue;
			}
			// Selling first pays for the rest.
			(offer.paysEmeralds() ? order : buys).add(i);
			left.put(i, times);
		}
		order.addAll(buys);
		if (order.isEmpty() && !problems.isEmpty()) KitAutopilot.say(NAME, String.join(", ", problems));
		return !order.isEmpty();
	}

	/** @return whether everything is done, or as much of it as possible */
	private boolean trade(LocalPlayer player) {
		while (!order.isEmpty()) {
			if (!clicks.ready()) return false;
			int index = order.getFirst();
			MerchantOffer offer = menu.getOffers().get(index);
			String key = Offer.key(offer.getResult().is(Items.EMERALD) ? offer.getCostA() : offer.getResult());
			if (left.get(index) <= 0 || offer.isOutOfStock()) {
				if (left.get(index) > 0) problems.add(KitAutopilot.name(key) + " is sold out");
				next();
				continue;
			}
			String locked = KitAutopilot.tracker().locks().payment(offer);
			if (locked != null) {
				problems.add("unlock your " + locked + ", because the villager would take it");
				next();
				continue;
			}
			if (!loaded) {
				menu.setSelectionHint(index);
				menu.tryMoveItems(index);
				player.connection.send(new ServerboundSelectTradePacket(index));
				clicks.spend();
				loaded = true;
				continue;
			}
			int paidFor = paidFor(offer);
			if (paidFor == 0) {
				if (reloaded) {
					noteShortage(offer, key);
					next();
				} else {
					// The payment ran out. Fill it up again once.
					loaded = false;
					reloaded = true;
				}
				continue;
			}
			boolean all = paidFor <= left.get(index) && fits(offer, paidFor);
			if (!all && !fits(offer, 1)) {
				problems.add("your inventory is full");
				return true;
			}
			reloaded = false;
			int before = offer.getUses();
			Slot result = menu.getSlot(RESULT_SLOT);
			if (all) {
				// Repeats the trade for as long as the payment lasts.
				clicks.move(result);
			} else {
				clicks.leftClick(result);
				putDown();
			}
			int times = offer.getUses() - before;
			if (times == 0) {
				problems.add("the trade did not go through");
				return true;
			}
			left.merge(index, -times, Integer::sum);
			boolean sold = offer.getResult().is(Items.EMERALD);
			traded.merge(sold ? "minecraft:emerald" : key, times * offer.getResult().getCount(), Integer::sum);
		}
		return true;
	}

	private void next() {
		order.removeFirst();
		loaded = false;
		reloaded = false;
	}

	/** How often the items in the payment slots are enough for. */
	private int paidFor(MerchantOffer offer) {
		if (!menu.getSlot(RESULT_SLOT).hasItem()) return 0;
		int times = Math.min(offer.getMaxUses() - offer.getUses(), menu.getSlot(0).getItem().getCount() / offer.getCostA().getCount());
		return offer.getCostB().isEmpty() ? times : Math.min(times, menu.getSlot(1).getItem().getCount() / offer.getCostB().getCount());
	}

	/** Whether the items bought and what is left of the payment both have room. Closing the trades drops the rest. */
	private boolean fits(MerchantOffer offer, int times) {
		int slots = slotsFor(offer.getResult(), times * offer.getResult().getCount());
		slots += slotsFor(menu.getSlot(0).getItem(), menu.getSlot(0).getItem().getCount() - times * offer.getCostA().getCount());
		if (!offer.getCostB().isEmpty()) slots += slotsFor(menu.getSlot(1).getItem(), menu.getSlot(1).getItem().getCount() - times * offer.getCostB().getCount());
		return slots <= Slots.carried(menu).stream().filter(slot -> !slot.hasItem()).count();
	}

	/** How many empty slots this many items need after filling up the stacks that are there. */
	private int slotsFor(ItemStack item, int count) {
		int room = Slots.with(Slots.carried(menu), stack -> ItemStack.isSameItemSameComponents(stack, item)).mapToInt(slot -> slot.getItem().getMaxStackSize() - slot.getItem().getCount()).sum();
		return Math.max(0, Math.ceilDiv(count - room, item.getMaxStackSize()));
	}

	private void putDown() {
		while (!menu.getCarried().isEmpty()) {
			Slot room = Slots.roomFor(Slots.carried(menu), menu.getCarried());
			if (room == null) return;
			clicks.leftClick(room);
		}
	}

	private void noteShortage(MerchantOffer offer, String key) {
		int times = Math.min(left.get(menu.getOffers().indexOf(offer)), offer.getMaxUses() - offer.getUses());
		List<Slot> all = new ArrayList<>(Slots.carried(menu));
		all.add(menu.getSlot(0));
		all.add(menu.getSlot(1));
		for (ItemStack cost : List.of(offer.getCostA(), offer.getCostB())) {
			if (cost.isEmpty()) continue;
			int missing = cost.getCount() * times - Slots.count(all, stack -> stack.is(cost.getItem()));
			if (missing <= 0) continue;
			if (cost.is(Items.EMERALD)) emeraldsShort += missing;
			else problems.add("need " + missing + " more " + KitAutopilot.name(Offer.key(cost)) + (offer.getResult().is(Items.EMERALD) ? "" : " for " + KitAutopilot.name(key)));
		}
	}

	private void finish(LocalPlayer player) {
		for (int slot = 0; slot < RESULT_SLOT; slot++) if (menu.getSlot(slot).hasItem()) clicks.move(menu.getSlot(slot));
		int blocks = Slots.count(Slots.carried(menu), stack -> stack.is(Items.EMERALD_BLOCK));
		if (emeraldsShort > 0 && blocks > 0) {
			blocksToBreak = Math.min(blocks, Math.ceilDiv(emeraldsShort, EMERALDS_PER_BLOCK));
			crafting = true;
			emeraldsExpected = 0;
			waited = 0;
			player.closeContainer();
			recount(player);
			return;
		}
		if (emeraldsShort > 0) problems.add("need " + emeraldsShort + " more emeralds");

		List<String> message = new ArrayList<>();
		if (!traded.isEmpty()) message.add(traded.entrySet().stream().map(entry -> "+" + entry.getValue() + " " + KitAutopilot.name(entry.getKey())).collect(Collectors.joining(", ")));
		message.addAll(problems);
		if (!message.isEmpty()) KitAutopilot.say(NAME, String.join(", ", message));
		finish(menu);
		if ((!traded.isEmpty() || passing) && !leaveToStickTrader()) {
			player.closeContainer();
			if (!traded.isEmpty()) recount(player);
		}
		traded.clear();
	}

	/** Trades show their result at once, also one that the server then does not do, and nothing corrects that after they have closed. */
	private void recount(LocalPlayer player) {
		if (!player.inventoryMenu.getCarried().isEmpty()) return;
		clicks.sync();
		recounting = true;
	}

	private void finish(MerchantMenu menu) {
		finished = menu;
		waited = 0;
	}

	private boolean leaveToStickTrader() {
		return STICK_TRADER && menu.getOffers().stream().anyMatch(offer -> offer.getCostA().is(Items.STICK) && offer.getResult().is(Items.EMERALD));
	}

	// Emerald blocks

	private void breakBlocks(Minecraft client, LocalPlayer player) {
		InventoryMenu inventory = player.inventoryMenu;
		Slot grid = inventory.getSlot(InventoryMenu.CRAFT_SLOT_START);
		List<Slot> carried = Slots.carried(inventory);
		int emeralds = Slots.count(carried, stack -> stack.is(Items.EMERALD));
		boolean clear = inventory.getInputGridSlots().stream().noneMatch(Slot::hasItem) && inventory.getCarried().isEmpty();
		if (!clicks.ready() || !clear || emeralds < emeraldsExpected) {
			if (++waited > CRAFT_TIMEOUT) {
				crafting = false;
				KitAutopilot.say(NAME, "could not turn emerald blocks into emeralds");
			}
			return;
		}
		waited = 0;
		Slot blocks = Slots.find(carried, stack -> stack.is(Items.EMERALD_BLOCK));
		int count = blocks == null ? 0 : Math.min(Math.min(blocksToBreak, blocks.getItem().getCount()), roomForEmeralds(carried) / EMERALDS_PER_BLOCK);
		if (count > 0) {
			// All in one go, so nothing else can touch the crafting grid in between.
			clicks.movePart(blocks, grid, count);
			clicks.move(inventory.getSlot(InventoryMenu.RESULT_SLOT));
			clicks.sync();
			blocksToBreak -= count;
			emeraldsExpected = emeralds + count * EMERALDS_PER_BLOCK;
			return;
		}
		crafting = false;
		if (emeraldsExpected == 0) {
			KitAutopilot.say(NAME, "no room to turn emerald blocks into emeralds");
		} else if (villager != null && villager.isAlive() && player.isWithinEntityInteractionRange(villager, 0)) {
			KitAutopilot.tracker().expectTrades(villager);
			client.gameMode.interact(player, villager, new EntityHitResult(villager), InteractionHand.MAIN_HAND);
			clicks.spend();
		}
	}

	private static int roomForEmeralds(List<Slot> carried) {
		int stack = Items.EMERALD.getDefaultMaxStackSize();
		return carried.stream().mapToInt(slot -> !slot.hasItem() ? stack : slot.getItem().is(Items.EMERALD) ? stack - slot.getItem().getCount() : 0).sum();
	}
}
