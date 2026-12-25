package gsetrunner.test;

import grindworker.GrindWorker;
import gsetrunner.PartHelp;
import gsetrunner.Spot;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Runs that have to make do with the villagers, prices and things that happen to be there. */
@SuppressWarnings("UnstableApiUsage")
public final class AvailableClientTest extends RunTest {
	/** Words from the names of the tests to run, or null for all. */
	private static final String CHOSEN = System.getenv("SAMPLES");
	private static final BlockPos WOOD = new BlockPos(-10, 101, -6);
	private static final BlockPos STASH = new BlockPos(8, 101, -8);
	private static final BlockPos ANVIL = new BlockPos(12, 101, -4);
	private static final BlockPos VILLAGERS = new BlockPos(3, 101, 8);

	/** Set while the server fells whole trees at once. */
	private boolean fells;
	/** Logs that the player cut. */
	private volatile int cut;

	@Override
	protected void run() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (!fells || !state.is(BlockTags.LOGS)) return;
			cut++;
			fell(level, pos);
		});
		joined(() -> {
			if (isChosen("prices")) prices();
			if (isChosen("restock")) restock();
			if (isChosen("nobody")) nobody();
			if (isChosen("anvil")) anvils();
			if (isChosen("fells")) fellsTrees();
		});
	}

	private static boolean isChosen(String name) {
		return CHOSEN == null || Arrays.asList(CHOSEN.split(",")).contains(name);
	}

	/** Places without trees and an XP farm. */
	private void places() {
		context.runOnClient(client -> {
			PartHelp.forgetPlaces();
			PartHelp.place(Spot.WOOD, WOOD);
			PartHelp.place(Spot.VILLAGERS, VILLAGERS);
			PartHelp.place(Spot.WORKSHOP, new BlockPos(13, 101, -2));
			PartHelp.place(Spot.STASH, STASH);
		});
		context.waitTicks(20);
	}

	private void levels(int levels) {
		onServer(() -> player().setExperienceLevels(levels));
	}

	private int uses(Villager villager, int trade) {
		return server.computeOnServer(s -> villager.getOffers().get(trade).getUses());
	}

	private List<String> needs() {
		List<String> needs = context.computeOnClient(client -> PartHelp.needsYou());
		System.out.println("RESULT log needs " + needs);
		return needs;
	}

	/** No Protection IV anywhere, other prices everywhere, one villager sold out and one out of reach. */
	private void prices() {
		fresh();
		Villager dear = villager(-2.5, 10.5, VillagerProfession.FLETCHER, 5, buys(40, Items.STICK));
		Villager cheap = villager(0.5, 10.5, VillagerProfession.FLETCHER, 5, buys(20, Items.STICK));
		Villager three = villager(3.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(6, new ItemStack(Items.BOOKSHELF), 12), sells(8, book(Enchantments.PROTECTION, 3), 12));
		Villager soldOut = villager(6.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(5, book(Enchantments.UNBREAKING, 3), 12));
		Villager open = villager(9.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(7, book(Enchantments.UNBREAKING, 3), 12), sells(30, book(Enchantments.PROTECTION, 3), 12));
		Villager walled = villager(12.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(1, book(Enchantments.UNBREAKING, 3), 12));
		onServer(() -> {
			while (!soldOut.getOffers().getFirst().isOutOfStock()) soldOut.getOffers().getFirst().increaseUses();
		});
		command("fill 11 101 9 13 104 12 minecraft:glass hollow");
		chest(WOOD, Blocks.CHEST, false, new ItemStack(Items.BIRCH_LOG, 64), new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.STICK, 30));
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET));
		set(ANVIL, Blocks.ANVIL);
		kit(1, helmet());
		give(new ItemStack(Items.COOKED_BEEF, 16));
		levels(40);
		places();
		startRun();
		boolean[] tooEarly = {false};
		await("a run with what is there", 6000, () -> onServer(() -> {
			if (dear.getOffers().getFirst().getUses() > 0 && !cheap.getOffers().getFirst().isOutOfStock()) tooEarly[0] = true;
		}));
		needs();
		check("combines two level III books", () -> inChest(STASH, stack -> isLike(stack, helmet())) == 1);
		check("says that it is ready", () -> result().contains("your kit is ready"));
		check("sells out whoever asks for the fewest sticks first", () -> uses(cheap, 0) == 16 && !tooEarly[0]);
		check("buys where it is cheapest of what is in stock", () -> uses(three, 1) == 2 && uses(open, 0) == 1 && uses(open, 1) == 0);
		check("can't get at the villager behind glass", () -> uses(walled, 0) == 0);
		check("has no more emeralds left than a trade gives", () -> carried(Items.EMERALD) + inChest(STASH, stack -> stack.is(Items.EMERALD)) < 16);
	}

	/** Everyone is sold out halfway, and has it again after a while. */
	private void restock() {
		fresh();
		Villager fletcher = villager(0.5, 10.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK));
		villager(3.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(24, book(Enchantments.PROTECTION, 4), 12));
		onServer(() -> {
			for (int i = 0; i < 4; i++) fletcher.getOffers().getFirst().increaseUses();
		});
		chest(WOOD, Blocks.CHEST, false, new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64));
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.BOOK, 3));
		set(ANVIL, Blocks.ANVIL);
		ItemStack want = enchant(new ItemStack(Items.DIAMOND_HELMET), Enchantments.PROTECTION, 4);
		kit(1, want);
		give(new ItemStack(Items.COOKED_BEEF, 16));
		levels(30);
		places();
		startRun();
		int[] waits = {0};
		boolean[] told = {false};
		await("a run that waits for a restock", 6000, () -> {
			if (!status().contains("waits until")) return;
			if (status().contains("buy Stick again")) told[0] = true;
			if (++waits[0] == 200) onServer(fletcher::restock);
		});
		check("waits until the fletcher buys again", () -> told[0] && waits[0] >= 200);
		check("then goes on to the end", () -> inChest(STASH, stack -> isLike(stack, want)) == 1);
	}

	/** Nobody sells Mending. Everything else still gets done. */
	private void nobody() {
		fresh();
		villager(0.5, 10.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK));
		Villager librarian = villager(3.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(9, book(Enchantments.UNBREAKING, 3), 12));
		chest(WOOD, Blocks.CHEST, false, new ItemStack(Items.SPRUCE_LOG, 64));
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.BOOK, 3));
		set(ANVIL, Blocks.ANVIL);
		kit(1, enchant(enchant(new ItemStack(Items.DIAMOND_HELMET), Enchantments.MENDING, 1), Enchantments.UNBREAKING, 3));
		give(new ItemStack(Items.COOKED_BEEF, 16));
		levels(30);
		places();
		startRun();
		await("a run without a seller", 6000);
		openScreen("key.kittracker.open");
		clickButton("Run");
		context.takeScreenshot("run-tab");
		moveTo(300, 200);
		context.getInput().scroll(-20);
		context.waitTicks(3);
		context.takeScreenshot("run-tab-end");
		close();
		check("says what nobody sells", () -> needs().stream().anyMatch(line -> line.contains("Mending") && line.contains("no villager here sells it")));
		check("buys the other book anyway", () -> uses(librarian, 0) == 1);
		check("says how far it got", () -> result().contains("0 of 1 kit ready"));
	}

	/** No anvil to begin with, and the one it makes breaks after the first use. The bag is half full of other things. */
	private void anvils() {
		fresh();
		villager(0.5, 10.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK));
		chest(WOOD, Blocks.CHEST, false);
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_HELMET), book(Enchantments.PROTECTION, 4), book(Enchantments.PROTECTION, 4), book(Enchantments.UNBREAKING, 3), book(Enchantments.UNBREAKING, 3),
				new ItemStack(Items.IRON_BLOCK, 7), new ItemStack(Items.IRON_INGOT, 14));
		set(ANVIL, Blocks.CRAFTING_TABLE);
		kit(2, helmet());
		ItemStack[] junk = new ItemStack[24];
		Arrays.fill(junk, new ItemStack(Items.COBBLESTONE, 64));
		junk[0] = new ItemStack(Items.COOKED_BEEF, 16);
		give(junk);
		levels(60);
		places();
		startRun();
		int[] broken = {0};
		await("a run without an anvil", 6000, () -> onServer(() -> {
			if (broken[0] > 0 || player().experienceLevel == 60) return;
			for (BlockPos pos : BlockPos.betweenClosed(ANVIL.offset(-8, 0, -8), ANVIL.offset(8, 3, 8))) {
				if (!level().getBlockState(pos).is(BlockTags.ANVIL)) continue;
				level().levelEvent(1029, pos, 0);
				level().removeBlock(pos, false);
				broken[0]++;
				return;
			}
		}));
		needs();
		check("the first anvil broke", () -> broken[0] == 1);
		check("makes another one and goes on", () -> inChest(STASH, stack -> isLike(stack, helmet())) == 2);
		check("keeps what the player carried", () -> carried(Items.COBBLESTONE) == 23 * 64);
		check("nothing was dropped", () -> dropped(stack -> true) == 0);
	}

	/** One log is enough on servers that fell the rest of the tree. */
	private void fellsTrees() {
		fresh();
		patch(-24, -7, 3, 2);
		villager(0.5, 10.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK));
		villager(3.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(3, book(Enchantments.PROTECTION, 4), 12));
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.BOOK, 3));
		set(ANVIL, Blocks.ANVIL);
		ItemStack want = enchant(new ItemStack(Items.DIAMOND_HELMET), Enchantments.PROTECTION, 4);
		kit(1, want);
		give(new ItemStack(Items.IRON_AXE), new ItemStack(Items.COOKED_BEEF, 16), new ItemStack(Items.SPRUCE_SAPLING, 32));
		levels(30);
		places();
		context.runOnClient(client -> PartHelp.place(Spot.TREES, new BlockPos(-20, 101, 3)));
		fells = true;
		cut = 0;
		context.runOnClient(client -> GrindWorker.config().treePlugin = true);
		startRun();
		await("a run on a server that fells trees", 6000);
		fells = false;
		context.runOnClient(client -> GrindWorker.config().treePlugin = false);
		System.out.println("RESULT log cut " + cut + " logs, " + result());
		check("cuts one log for the whole patch", () -> cut == 1);
		check("plants the whole patch again", () -> server.computeOnServer(s -> BlockPos.betweenClosedStream(-24, 101, -7, -19, 101, -4).allMatch(pos -> level().getBlockState(pos).is(BlockTags.SAPLINGS))));
		check("gets there with whole trees", () -> inChest(STASH, stack -> isLike(stack, want)) == 1);
		check("leaves no logs lying around", () -> server.computeOnServer(s -> level().getEntitiesOfClass(ItemEntity.class, AREA, any -> any.getItem().is(ItemTags.LOGS) && any.getY() < 104)).isEmpty());
	}

	private static void fell(Level level, BlockPos from) {
		Deque<BlockPos> open = new ArrayDeque<>(List.of(from));
		Set<BlockPos> seen = new HashSet<>(open);
		while (!open.isEmpty()) {
			BlockPos log = open.remove();
			for (BlockPos pos : BlockPos.betweenClosed(log.offset(-1, -1, -1), log.offset(1, 1, 1))) {
				if (!level.getBlockState(pos).is(BlockTags.LOGS) || !seen.add(pos.immutable())) continue;
				open.add(pos.immutable());
				Block.dropResources(level.getBlockState(pos), level, pos);
				level.removeBlock(pos, false);
			}
		}
	}
}
