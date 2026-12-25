package gsetrunner.test;

import grindworker.GrindWorker;
import gsetrunner.PartHelp;
import gsetrunner.Spot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;

/** Nobody walks to a fletcher with empty hands. */
@SuppressWarnings("UnstableApiUsage")
public final class LoadClientTest extends RunTest {
	/** Words from the names of the tests to run, or null for all. */
	private static final String CHOSEN = System.getenv("SAMPLES");
	private static final BlockPos STASH = new BlockPos(8, 101, -8);
	private static final BlockPos ANVIL = new BlockPos(12, 101, -4);
	private static final int PRICE = 32;

	/** What was in the bag when the trades of a fletcher opened. */
	private record Opening(int sticks, int logs) {
		int worth() {
			return sticks + logs * 8;
		}
	}

	private final List<Opening> openings = new ArrayList<>();
	private final List<Villager> fletchers = new ArrayList<>();
	private boolean open;
	private ItemStack want;

	@Override
	protected void run() {
		joined(() -> {
			if (isChosen("empty")) empty();
			if (isChosen("few")) few();
			if (isChosen("scarce")) scarce();
			if (isChosen("crowded")) crowded();
			if (isChosen("off")) off();
			if (isChosen("broken")) broken();
			if (isChosen("missing")) missing();
		});
	}

	private static boolean isChosen(String name) {
		return CHOSEN == null || Arrays.asList(CHOSEN.split(",")).contains(name);
	}

	/** Trees, master fletchers, one book to buy and no chest for wood. */
	private void base(ItemStack... carried) {
		base(12, carried);
	}

	/** @param trees 0 for three thin trees, or else a patch of big ones */
	private void base(int trees, ItemStack... carried) {
		fresh();
		if (trees > 0) patch(-24, -7, 3, 2);
		else for (int x = -26; x <= -14; x += 6) tree("spruce", x, 0);
		fletchers.clear();
		for (int i = 0; i < 3; i++) fletchers.add(villager(-2.5 + 3 * i, 10.5, VillagerProfession.FLETCHER, 5, buys(PRICE, Items.STICK)));
		villager(9.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(14, book(Enchantments.PROTECTION, 4), 12));
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.BOOK, 3));
		set(ANVIL, Blocks.ANVIL);
		want = enchant(new ItemStack(Items.DIAMOND_HELMET), Enchantments.PROTECTION, 4);
		kit(1, want);
		List<ItemStack> bag = new ArrayList<>(List.of(new ItemStack(Items.IRON_AXE), new ItemStack(Items.COOKED_BEEF, 16), new ItemStack(Items.SPRUCE_SAPLING, 24)));
		bag.addAll(List.of(carried));
		give(bag.toArray(ItemStack[]::new));
		onServer(() -> player().setExperienceLevels(30));
		context.runOnClient(client -> {
			PartHelp.forgetPlaces();
			PartHelp.place(Spot.TREES, new BlockPos(-20, 101, 3));
			PartHelp.place(Spot.VILLAGERS, new BlockPos(3, 101, 8));
			PartHelp.place(Spot.WORKSHOP, new BlockPos(13, 101, -2));
			PartHelp.place(Spot.STASH, STASH);
		});
		context.waitTicks(20);
		openings.clear();
		open = false;
	}

	/** Writes down every time a fletcher is opened. */
	private void watch() {
		// It opens everyone once to see the prices, whatever is in the bag.
		if (status().contains("opens villager")) return;
		onServer(() -> {
			boolean now = fletchers.stream().anyMatch(villager -> villager.getTradingPlayer() != null);
			if (now && !open) openings.add(new Opening(count(Items.STICK.getDefaultInstance()), player().getInventory().getNonEquipmentItems().stream().filter(stack -> stack.is(ItemTags.LOGS)).mapToInt(ItemStack::getCount).sum()));
			open = now;
		});
	}

	private int count(ItemStack like) {
		return player().getInventory().getNonEquipmentItems().stream().filter(stack -> stack.is(like.getItem())).mapToInt(ItemStack::getCount).sum();
	}

	private void neverEmptyHanded() {
		System.out.println("RESULT log opened with " + openings);
		check("sells to a fletcher", () -> !openings.isEmpty());
		check("always has sticks for at least one trade", () -> openings.stream().allMatch(opening -> opening.sticks() >= PRICE));
	}

	/** Nothing in the bag but an axe. */
	private void empty() {
		base();
		startRun();
		await("a run with an empty bag", 6000, this::watch);
		neverEmptyHanded();
		check("brings enough for the whole book the first time", () -> !openings.isEmpty() && openings.getFirst().worth() >= 14 * PRICE);
		check("makes the helmet", () -> inChest(STASH, stack -> isLike(stack, want)) == 1);
	}

	/** Enough for one trade, which is not worth the walk. */
	private void few() {
		base(new ItemStack(Items.SPRUCE_LOG, 5));
		startRun();
		await("a run with five logs", 6000, this::watch);
		neverEmptyHanded();
		check("fetches more wood before the first trade", () -> !openings.isEmpty() && openings.getFirst().worth() >= 14 * PRICE);
		check("makes the helmet", () -> inChest(STASH, stack -> isLike(stack, want)) == 1);
	}

	/** Three trees are not enough, so it sells what they gave while it waits for them. */
	private void scarce() {
		base(0);
		startRun();
		await("the first sale with three trees", 3000, () -> {
			watch();
			if (carried(Items.EMERALD) > 0 && !status().isEmpty() && !open) press("key.gsetrunner.run");
		});
		neverEmptyHanded();
		check("sells all of it", () -> openings.getFirst().worth() >= 3 * 4 * 8);
	}

	/** Two free slots in the bag, none in the chest, and still a helmet to make. */
	private void crowded() {
		base(0);
		ItemStack[] full = new ItemStack[27];
		Arrays.fill(full, new ItemStack(Items.DIRT, 64));
		full[13] = new ItemStack(Items.DIAMOND_HELMET);
		chest(STASH, Blocks.CHEST, false, full);
		ItemStack[] bag = new ItemStack[34];
		Arrays.fill(bag, new ItemStack(Items.COBBLESTONE, 64));
		bag[0] = new ItemStack(Items.COOKED_BEEF, 16);
		bag[20] = book(Enchantments.PROTECTION, 4);
		give(bag);
		startRun();
		await("a run with hardly any room", 1200, this::watch);
		check("still makes the helmet", () -> inChest(STASH, stack -> isLike(stack, want)) == 1);
		check("throws nothing away", () -> dropped(stack -> true) == 0 && carried(Items.COBBLESTONE) == 32 * 64);
	}

	/** Stick Trader is switched off, as it is on some servers to begin with. */
	private void off() {
		base();
		press("key.sticktrader.toggle");
		context.waitTicks(5);
		give(new ItemStack(Items.IRON_AXE), new ItemStack(Items.SPRUCE_LOG, 64));
		String problem = context.computeOnClient(client -> gsetrunner.GsetRunner.start());
		System.out.println("RESULT log start says " + problem);
		await("a run with Stick Trader off", 1200, this::watch);
		System.out.println("RESULT log opened with " + openings);
		check("says that Stick Trader is off", () -> problem != null && problem.contains("Stick Trader is off"));
		check("does not walk to a fletcher for nothing", openings::isEmpty);
		press("key.sticktrader.toggle");
	}

	/** On a loader that is too old for Baritone it says so, and walks by itself only if the player chose that. */
	private void missing() {
		if (FabricLoader.getInstance().isModLoaded("baritone")) return;
		base(new ItemStack(Items.SPRUCE_LOG, 64));
		context.runOnClient(client -> GrindWorker.config().baritone = true);
		String problem = context.computeOnClient(client -> gsetrunner.GsetRunner.start());
		System.out.println("RESULT log start says " + problem);
		check("says which loader it takes", () -> problem != null && problem.contains("Fabric Loader 0.19.3") && status().isEmpty());
		context.runOnClient(client -> GrindWorker.config().baritone = false);
		String chosen = context.computeOnClient(client -> gsetrunner.GsetRunner.start());
		check("starts with the built-in path finder once that is chosen", () -> chosen == null);
		press("key.gsetrunner.run");
	}

	/** Stick Trader is switched off in the middle of a run. */
	private void broken() {
		base(new ItemStack(Items.SPRUCE_LOG, 64));
		startRun();
		boolean[] off = {false};
		await("a run that loses Stick Trader", 2400, () -> {
			watch();
			if (off[0] || status().isEmpty() || status().contains("gets ready")) return;
			off[0] = true;
			press("key.sticktrader.toggle");
		});
		System.out.println("RESULT log opened with " + openings + ", needs " + context.computeOnClient(client -> PartHelp.needsYou()));
		check("ends with the reason", () -> off[0] && result().contains("Stick Trader is off"));
		check("opens no fletcher without sticks", () -> openings.stream().allMatch(opening -> opening.sticks() >= PRICE));
		press("key.sticktrader.toggle");
	}
}
