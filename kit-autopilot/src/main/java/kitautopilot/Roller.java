package kitautopilot;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import kittracker.Offer;
import kittracker.Tracker;
import kittracker.plan.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Breaks and replaces a lectern until its librarian sells the wanted book at a good price. */
public final class Roller {
	private static final String NAME = "Librarian Roller";
	private static final int SEARCH_RADIUS = 4;
	private static final int OPEN_TIMEOUT = 100;
	private static final int BREAK_TIMEOUT = 400;
	private static final int JOB_TIMEOUT = 600;
	private static final int HINT_TICKS = 40;
	private static final int PLACE_TICKS = 5;
	private static final int MAX_PLACING = 10;

	private enum Phase { OFF, OPENING, BREAKING, LOSING_JOB, PLACING, FINDING_JOB }

	private static Phase phase = Phase.OFF;

	private final Config config;
	private final Clicks clicks;
	private BlockPos lectern;
	private Villager villager;
	private int waited;
	private boolean asked;
	private int placings;
	private int rolls;
	private int selectedBefore;
	private String last = "";

	Roller(Config config, Clicks clicks) {
		this.config = config;
		this.clicks = clicks;
	}

	public static boolean isBreaking() {
		return phase == Phase.BREAKING;
	}

	boolean isRolling() {
		return phase != Phase.OFF;
	}

	void stop() {
		phase = Phase.OFF;
		villager = null;
	}

	private void stop(LocalPlayer player, String message) {
		if (phase == Phase.BREAKING) Minecraft.getInstance().gameMode.stopDestroyBlock();
		player.getInventory().setSelectedSlot(selectedBefore);
		stop();
		KitAutopilot.sayInChat(NAME, message);
	}

	private void enter(Phase next) {
		phase = next;
		waited = 0;
		asked = false;
	}

	void toggle(Minecraft client) {
		LocalPlayer player = client.player;
		if (isRolling()) {
			stop(player, "stopped after " + count());
			return;
		}
		if (!config.roller) {
			KitAutopilot.say(NAME, "switched off in the Autopilot tab");
			return;
		}
		String problem = begin(player);
		if (problem != null) KitAutopilot.say(NAME, problem);
	}

	private String count() {
		return rolls + (rolls == 1 ? " roll" : " rolls");
	}

	/** @return why it cannot start, or null */
	private String begin(LocalPlayer player) {
		// The one closest to the middle of the screen, so it still works through a gap or a trapdoor.
		Vec3 eyes = player.getEyePosition();
		Vec3 view = player.getViewVector(1);
		lectern = Stations.inReach(state -> state.is(Blocks.LECTERN)).stream().map(BlockHitResult::getBlockPos)
				.max(Comparator.comparingDouble(pos -> Vec3.atCenterOf(pos).subtract(eyes).normalize().dot(view))).orElse(null);
		if (lectern == null) return "look at a lectern with a librarian next to it";
		villager = player.level().getEntitiesOfClass(Villager.class, new AABB(lectern).inflate(SEARCH_RADIUS), near -> !near.isBaby() && isLibrarianOrJobless(near)).stream()
				.min(Comparator.comparingDouble(near -> lectern.distToCenterSqr(near.position()))).orElse(null);
		if (villager == null) return "no librarian next to this lectern";
		if (villager.getVillagerData().level() > 1) return "this librarian has been traded with, so its trades cannot change";
		if (!player.isWithinEntityInteractionRange(villager, 0)) return "stand close enough to reach the librarian too";
		KitAutopilot.tracker().refresh();
		if (!config.rollFor.isEmpty() || KitAutopilot.tracker().plan().steps().stream().anyMatch(step -> isBook(step.output()) && !alreadySold(step.output(), villager.getUUID()))) {
			rolls = 0;
			last = "";
			selectedBefore = player.getInventory().getSelectedSlot();
			enter(jobless(villager) ? Phase.FINDING_JOB : Phase.OPENING);
			return null;
		}
		return "your plan needs no other books. Pick one in the Autopilot tab";
	}

	private static boolean isBook(String key) {
		return Keys.item(key).equals(Keys.ENCHANTED_BOOK);
	}

	private static boolean jobless(Villager villager) {
		return villager.getVillagerData().profession().is(VillagerProfession.NONE);
	}

	private static boolean isLibrarianOrJobless(Villager villager) {
		return jobless(villager) || villager.getVillagerData().profession().is(VillagerProfession.LIBRARIAN);
	}

	/** Whether another known villager sells this book for a price the player accepts. */
	private boolean alreadySold(String book, UUID exceptBy) {
		return KitAutopilot.tracker().traders().all().stream().filter(trader -> !trader.id.equals(exceptBy)).flatMap(trader -> trader.offers.stream())
				.anyMatch(offer -> offer.cost().is(Items.EMERALD) && !Config.isTooDear(offer.cost().getCount(), config.maxRollPrice) && Offer.key(offer.gives()).equals(book));
	}

	void tick(Minecraft client, LocalPlayer player) {
		if (phase == Phase.OFF) return;
		waited++;
		if (!villager.isAlive()) {
			stop(player, "the librarian is gone");
			return;
		}
		if (!player.isWithinBlockInteractionRange(lectern, 0)) {
			stop(player, "stopped after " + count() + ", you are out of reach");
			return;
		}
		boolean tradesOpen = player.containerMenu instanceof MerchantMenu;
		if (phase != Phase.OPENING && (client.gui.screen() != null || player.containerMenu != player.inventoryMenu)) {
			// Waits while the player looks at something else.
			waited--;
			return;
		}
		switch (phase) {
			case OPENING -> {
				if (tradesOpen) {
					judge(player, (MerchantMenu) player.containerMenu);
				} else if (!player.isWithinEntityInteractionRange(villager, 0)) {
					if (waited > OPEN_TIMEOUT) stop(player, "the librarian walked out of reach. Close it in, so it stays at the lectern");
					asked = false;
				} else if (waited > OPEN_TIMEOUT) {
					stop(player, "could not open the librarian's trades");
				} else if (!asked) {
					asked = true;
					KitAutopilot.tracker().expectTrades(villager);
					client.gameMode.interact(player, villager, new EntityHitResult(villager), InteractionHand.MAIN_HAND);
					clicks.spend();
				}
			}
			case BREAKING -> breakLectern(client, player);
			case LOSING_JOB -> {
				if (jobless(villager) && hasLectern(player)) enter(Phase.PLACING);
				else if (waited == HINT_TICKS && !hasLectern(player)) KitAutopilot.say(NAME, "stand right at the lectern to pick it up, or carry a few spare ones");
				else if (waited > JOB_TIMEOUT) stop(player, jobless(villager) ? "no lectern left to put back" : "the librarian keeps its job. Is there another lectern nearby?");
			}
			case PLACING -> placeLectern(client, player);
			case FINDING_JOB -> {
				if (!jobless(villager)) {
					if (villager.getVillagerData().profession().is(VillagerProfession.LIBRARIAN)) enter(Phase.OPENING);
					else stop(player, "the villager took a different job");
				} else if (waited > JOB_TIMEOUT) {
					stop(player, "the villager does not take the lectern. It has to be able to walk up to it");
				}
			}
			default -> { }
		}
	}

	// Trades

	private void judge(LocalPlayer player, MerchantMenu menu) {
		if (menu.getOffers().isEmpty()) return;
		if (menu.getTraderXp() > 0 || menu.getTraderLevel() > 1) {
			stop(player, "this librarian has been traded with, so its trades cannot change");
			return;
		}
		Tracker tracker = KitAutopilot.tracker();
		tracker.refresh();
		StringBuilder books = new StringBuilder();
		for (Offer offer : menu.getOffers().stream().map(Offer::of).toList()) {
			if (!offer.gives().is(Items.ENCHANTED_BOOK)) continue;
			String key = Offer.key(offer.gives());
			int price = offer.cost().getCount();
			boolean wanted = config.rollFor.isEmpty() ? tracker.timesWanted(offer) > 0 && !alreadySold(key, villager.getUUID()) : key.equals(config.rollFor);
			if (wanted && !Config.isTooDear(price, config.maxRollPrice)) {
				player.playSound(SoundEvents.PLAYER_LEVELUP, 1, 1);
				stop(player, KitAutopilot.name(key) + " for " + price + " emeralds after " + count() + ". Buy one so the librarian keeps it");
				return;
			}
			books.append(books.isEmpty() ? "" : ", ").append(KitAutopilot.name(key)).append(" for ").append(price);
		}
		last = books.isEmpty() ? "no book" : books.toString();
		rolls++;
		player.closeContainer();
		KitAutopilot.say(NAME, count() + ", last: " + last);
		enter(Phase.BREAKING);
	}

	// Lectern

	private void breakLectern(Minecraft client, LocalPlayer player) {
		BlockState state = player.level().getBlockState(lectern);
		if (!state.is(Blocks.LECTERN)) {
			enter(Phase.LOSING_JOB);
			return;
		}
		if (waited > BREAK_TIMEOUT) {
			stop(player, "could not break the lectern");
			return;
		}
		Inventory inventory = player.getInventory();
		int best = inventory.getSelectedSlot();
		for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) if (inventory.getItem(slot).getDestroySpeed(state) > inventory.getItem(best).getDestroySpeed(state)) best = slot;
		inventory.setSelectedSlot(best);
		BlockHitResult hit = Stations.look(lectern);
		if (client.gameMode.continueDestroyBlock(lectern, hit == null ? Direction.UP : hit.getDirection())) {
			player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
		}
	}

	private static boolean hasLectern(LocalPlayer player) {
		return player.getInventory().contains(stack -> stack.is(Items.LECTERN));
	}

	private void placeLectern(Minecraft client, LocalPlayer player) {
		if (player.level().getBlockState(lectern).is(Blocks.LECTERN)) {
			// The server had a moment to object.
			if (waited > PLACE_TICKS) {
				player.getInventory().setSelectedSlot(selectedBefore);
				placings = 0;
				enter(Phase.FINDING_JOB);
			}
			return;
		}
		if (waited != 1 && waited % (4 * PLACE_TICKS) != 0) return;
		if (placings++ >= MAX_PLACING || !hasLectern(player)) {
			placings = 0;
			stop(player, "could not put the lectern back");
			return;
		}
		if (!holdLectern(client, player)) return;
		for (BlockHitResult hit : supports(player)) if (Stations.use(hit)) break;
		clicks.spend();
		waited = 1;
	}

	/** Selects the lectern, bringing it into the hotbar first if needed. */
	private static boolean holdLectern(Minecraft client, LocalPlayer player) {
		Inventory inventory = player.getInventory();
		List<ItemStack> items = inventory.getNonEquipmentItems();
		int found = 0;
		while (found < items.size() && (!items.get(found).is(Items.LECTERN) || !Inventory.isHotbarSlot(found) && KitAutopilot.tracker().isKept(items.get(found)))) found++;
		if (found == items.size()) return false;
		if (!Inventory.isHotbarSlot(found)) {
			int target = inventory.getSelectedSlot();
			for (int slot = Inventory.getSelectionSize() - 1; slot >= 0; slot--) if (items.get(slot).isEmpty()) target = slot;
			for (int slot = 0; slot < Inventory.getSelectionSize() && KitAutopilot.tracker().locks().isLocked(target); slot++) target = slot;
			if (KitAutopilot.tracker().locks().isLocked(target)) return false;
			client.gameMode.handleContainerInput(player.inventoryMenu.containerId, found, target, ContainerInput.SWAP, player);
			found = target;
		}
		inventory.setSelectedSlot(found);
		return true;
	}

	/** Sides of nearby blocks that a lectern can be placed against, the floor first. */
	private List<BlockHitResult> supports(LocalPlayer player) {
		return List.of(Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP).stream().filter(side -> {
			BlockPos neighbour = lectern.relative(side);
			BlockState state = player.level().getBlockState(neighbour);
			return state.isFaceSturdy(player.level(), neighbour, side.getOpposite()) && state.getMenuProvider(player.level(), neighbour) == null;
		}).map(side -> new BlockHitResult(Vec3.atCenterOf(lectern).relative(side, 0.5), side.getOpposite(), lectern.relative(side), false)).toList();
	}
}
