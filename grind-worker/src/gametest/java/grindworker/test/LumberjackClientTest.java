package grindworker.test;

import grindworker.Field;
import grindworker.GrindWorker;
import grindworker.Lumberjack;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** Fells trees that the game itself has grown. */
@SuppressWarnings("UnstableApiUsage")
public final class LumberjackClientTest extends WorkerTest {
	private static final BlockPos LOW = new BlockPos(-13, 101, -13);
	private static final BlockPos HIGH = new BlockPos(31, 145, 13);

	@Override
	protected void run() {
		joined(() -> {
			tree("oak", "an oak", 1, 0, Items.OAK_SAPLING);
			tree("mega_spruce", "a big spruce", 1, 0, Items.SPRUCE_SAPLING);
			tree("fancy_oak", "a big oak with branches", 1, 2, Items.OAK_SAPLING);
			tree("dark_oak", "a dark oak", 1, 2, Items.DARK_OAK_SAPLING);
			tree("acacia", "an acacia", 1, 1, Items.ACACIA_SAPLING);
			tree("birch", "a birch without an axe", 0, 0, Items.BIRCH_SAPLING);
			tree("mega_jungle_tree", "a big jungle tree", 1, 6, Items.JUNGLE_SAPLING);
			listen();
			patch("whole", "a patch that falls at once", Plugin.PATCH, 3, 3, 64);
			patch("slow", "a patch that falls bit by bit", Plugin.SLOWLY, 3, 2, 64);
			patch("hang", "a server that hangs after the first cut", Plugin.SLOWLY, 2, 1, 64);
			patch("low", "trees with leaves down to the ground", Plugin.PATCH, 2, 2, 64);
			patch("low-hand", "trees with leaves down to the ground cut by hand", null, 2, 1, 64);
			patch("one", "a patch that falls tree by tree", Plugin.TREE, 4, 2, 64);
			patch("some", "a patch with a plugin that stops after 100 logs", Plugin.SOME, 3, 2, 64);
			patch("wrong", "the vanilla mode where the server fells trees", Plugin.PATCH, 3, 2, 64);
			patch("high", "a plugin that stops and nothing to climb on", Plugin.SOME, 2, 1, 64);
			patch("full", "a patch cut by hand until the bag is full", null, 2, 1, 8);
			patch("bag", "a patch that goes straight into the bag", Plugin.INTO_BAG, 3, 2, 64);
			patch("short", "a patch with too few saplings", Plugin.TREE, 2, 2, 10);
			patch("hand", "a patch cut by hand", null, 2, 2, 64);
			patch("inner", "a patch with a tree in the middle cut by hand", null, 3, 3, 64);
			patch("none", "plugin mode without a plugin", Plugin.NONE, 3, 1, 64);
			// The floor is podzol, and what is around it is not.
			patch("field-sand", "a podzol field in the sand", Plugin.PATCH, 4, 3, 64);
			patch("field-air", "a podzol field with air around it", Plugin.PATCH, 3, 2, 64);
			patch("field-gap", "a podzol field where some trees are missing", Plugin.PATCH, 3, 3, 64);
			patch("field-hand", "a podzol field cut by hand", null, 2, 1, 64);
			patch("field-bare", "a podzol field where nothing grows", Plugin.PATCH, 4, 4, 64);
			house();
			worn();
			claimed();
		});
	}

	private volatile Plugin plugin = Plugin.NONE;
	/** Logs that the player cut. */
	private volatile int cut;
	private final Deque<BlockPos> falling = new ArrayDeque<>();
	private long fallAt;
	private volatile boolean hangs;
	/** For how many ticks the logs near the ground have been there. */
	private final Map<Integer, Integer> lying = new HashMap<>();

	private int logs() {
		return server.computeOnServer(s -> {
			int count = 0;
			for (BlockPos pos : BlockPos.betweenClosed(LOW, HIGH)) if (level().getBlockState(pos).is(BlockTags.LOGS)) count++;
			return count;
		});
	}

	private int saplings() {
		return server.computeOnServer(s -> {
			int count = 0;
			for (BlockPos pos : BlockPos.betweenClosed(LOW, HIGH)) if (level().getBlockState(pos).is(BlockTags.SAPLINGS)) count++;
			return count;
		});
	}

	private void forest() {
		fresh(0.5, 0.5, -90);
		command("fill -12 99 -12 30 99 12 minecraft:stone");
		command("fill -12 100 -12 30 100 12 minecraft:dirt");
	}

	private void grow(String feature, BlockPos pos) {
		for (int i = 0; i < 5; i++) {
			command("place feature minecraft:" + feature + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
			if (logs() > 0) break;
		}
		context.waitTicks(10);
	}

	/** @param axes how many axes the player has @param left how many logs may stay where nobody gets to */
	private void tree(String feature, String name, int axes, int left, Item sapling) {
		if (System.getenv("TREES") != null && !System.getenv("TREES").contains(feature)) return;
		forest();
		grow(feature, new BlockPos(8, 101, 0));
		int all = logs();
		if (axes > 0) give(new ItemStack(Items.STICK), enchant(new ItemStack(Items.DIAMOND_AXE), Enchantments.EFFICIENCY, 5), new ItemStack(sapling, 16));
		else give(new ItemStack(Items.STICK), new ItemStack(sapling, 16));
		System.out.println("RESULT timing " + name + " has " + all + " logs");
		start(() -> new Lumberjack(1));
		await(name, 3500);
		context.takeScreenshot("tree-" + feature);
		System.out.println("RESULT state still there: " + server.computeOnServer(s -> BlockPos.betweenClosedStream(LOW, HIGH).filter(pos -> level().getBlockState(pos).is(BlockTags.LOGS)).map(BlockPos::toShortString).limit(12).toList()));
		check(name + " is gone", () -> all > 3 && logs() <= left);
		check(name + ": the logs are in the bag", () -> carried(stack -> stack.is(ItemTags.LOGS)) >= all - left - 2 - all / 20);
		check(name + ": new saplings stand there", () -> saplings() == (feature.startsWith("mega") || feature.equals("dark_oak") ? 4 : 1));
		check(name + ": the player is back on the ground", () -> server.computeOnServer(s -> player().getY() == 101 && player().getHealth() == 20 && player().getMainHandItem().is(Items.STICK)));
	}

	/** What the server does with the rest of a tree when a player cuts one log of it. */
	private enum Plugin { NONE, PATCH, TREE, SOME, SLOWLY, INTO_BAG }

	private void listen() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (!state.is(BlockTags.LOGS)) return;
			cut++;
			if (plugin == Plugin.NONE) return;
			List<BlockPos> rest = connected(level, pos);
			switch (plugin) {
				case PATCH -> rest.forEach(log -> level.destroyBlock(log, true));
				case TREE -> rest.stream().filter(log -> log.getX() / 2 == pos.getX() / 2 && log.getZ() / 2 == pos.getZ() / 2).forEach(log -> level.destroyBlock(log, true));
				case SOME -> rest.stream().sorted(Comparator.comparingDouble(log -> log.distSqr(pos))).limit(100).forEach(log -> level.destroyBlock(log, true));
				case SLOWLY -> {
					falling.clear();
					falling.addAll(rest);
					fallAt = level.getGameTime() + 25;
					if (hangs) hang();
				}
				default -> rest.forEach(log -> {
					player.getInventory().add(new ItemStack(level.getBlockState(log).getBlock()));
					level.removeBlock(log, false);
				});
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(s -> {
			Set<Integer> there = s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(LOW).minmax(new AABB(HIGH)), item -> item.getItem().is(ItemTags.LOGS) && item.getY() < 105).stream().map(ItemEntity::getId).collect(Collectors.toSet());
			lying.keySet().retainAll(there);
			there.forEach(id -> lying.merge(id, 1, Integer::sum));
		});
		ServerTickEvents.END_SERVER_TICK.register(s -> {
			if (falling.isEmpty() || level().getGameTime() < fallAt) return;
			BlockPos log = falling.poll();
			if (!level().getBlockState(log).is(BlockTags.LOGS)) return;
			level().destroyBlock(log, true);
			fallAt = level().getGameTime() + 2;
		});
	}

	/** The server does nothing at all for a while, as when it saves a large world. */
	private void hang() {
		hangs = false;
		try {
			Thread.sleep(3500);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static List<BlockPos> connected(Level level, BlockPos from) {
		List<BlockPos> found = new ArrayList<>();
		Deque<BlockPos> open = new ArrayDeque<>(List.of(from));
		while (!open.isEmpty()) {
			BlockPos log = open.poll();
			for (BlockPos pos : BlockPos.betweenClosed(log.offset(-1, -1, -1), log.offset(1, 1, 1))) {
				if (!level.getBlockState(pos).is(BlockTags.LOGS) || found.contains(pos)) continue;
				found.add(pos.immutable());
				open.add(pos.immutable());
			}
		}
		found.sort(Comparator.comparingInt(BlockPos::getY));
		return found;
	}

	/** Logs that lie below this height. */
	private int fallen(int below) {
		return server.computeOnServer(s -> level().getEntitiesOfClass(ItemEntity.class, new AABB(LOW).minmax(new AABB(HIGH)), item -> item.getItem().is(ItemTags.LOGS) && item.getY() < below).stream().mapToInt(item -> item.getItem().getCount()).sum());
	}

	/** Podzol where the trees go, and sand or air around it. */
	private void field(boolean air, int width, int depth) {
		fresh(0.5, 0.5, -90);
		command("fill -12 99 -12 30 99 12 minecraft:stone");
		command("fill -12 100 -12 30 100 12 minecraft:" + (air ? "air" : "sand"));
		if (air) command("tp @p 0.5 100 0.5 -90 0");
		command("fill 8 100 0 " + (7 + 2 * width) + " 100 " + (2 * depth - 1) + " minecraft:podzol");
		context.waitTicks(5);
	}

	/** Big spruces without a gap between them. @param how what the server does, or null for the mode in which every log is cut */
	private void patch(String key, String name, Plugin how, int width, int depth, int carries) {
		if (System.getenv("TREES") != null && !List.of(System.getenv("TREES").split(",")).contains(key)) return;
		boolean field = key.startsWith("field");
		if (field) field(key.equals("field-air"), width, depth);
		else forest();
		int trees = width * depth;
		// These never grew, but their spots belong to the field.
		List<Integer> missing = key.equals("field-bare") ? IntStream.range(0, trees).boxed().toList() : key.equals("field-gap") ? List.of(1, 5, 6) : List.of();
		List<BlockPos> spots = new ArrayList<>();
		int all = 0;
		for (int i = 0; i < trees; i++) {
			BlockPos corner = new BlockPos(8 + i % width * 2, 101, i / width * 2);
			for (int tries = missing.contains(i) ? 9 : 0; tries < 9 && logs() < all + 40; tries++) command("place feature minecraft:mega_spruce " + corner.getX() + " 101 " + corner.getZ());
			all = logs();
			for (int spot = 0; spot < 4; spot++) spots.add(corner.offset(spot % 2, 0, spot / 2));
		}
		int grown = all;
		if (key.startsWith("low")) command("fill 3 101 -5 " + (12 + 2 * width) + " 103 " + (4 + 2 * depth) + " minecraft:spruce_leaves[distance=4] replace air");
		context.waitTicks(10);
		give(new ItemStack(Items.STICK), enchant(new ItemStack(Items.DIAMOND_AXE), Enchantments.EFFICIENCY, 5), new ItemStack(Items.SPRUCE_SAPLING, carries), key.equals("some") ? new ItemStack(Items.DIRT, 64) : key.equals("high") ? new ItemStack(Items.COBBLESTONE, 64) : ItemStack.EMPTY);
		if (key.equals("full")) {
			// Two slots are left.
			for (int slot = 0; slot < 27; slot++) command("item replace entity @a inventory." + slot + " with minecraft:cobblestone 64");
			for (int slot = 3; slot < 7; slot++) command("item replace entity @a hotbar." + slot + " with minecraft:cobblestone 64");
		}
		context.runOnClient(client -> GrindWorker.config().treePlugin = how != null && !key.equals("wrong"));
		onServer(() -> {
			cut = 0;
			falling.clear();
			plugin = how == null ? Plugin.NONE : how;
			hangs = key.equals("hang");
		});
		boolean byHand = how == null || how == Plugin.NONE;
		// Every log by hand takes so long that the first new trees would be back before the last old one is gone.
		command("gamerule random_tick_speed " + (byHand ? 0 : 3));
		System.out.println("RESULT timing " + name + ": " + trees + " trees, " + all + " logs");
		context.takeScreenshot("patch-" + key);
		int grew = trees - missing.size();
		check(name + ": all trees grew without a gap", () -> server.computeOnServer(s -> spots.stream().filter(pos -> level().getBlockState(pos).is(BlockTags.LOGS)).count() == grew * 4L));
		if (field) {
			Field found = context.computeOnClient(client -> Field.near(client.level, client.player.blockPosition(), 32));
			System.out.println("RESULT state " + name + ": found " + found);
			check(name + ": finds the whole rectangle", () -> found != null && found.corner().equals(new BlockPos(8, 101, 0)) && found.width() == 2 * width && found.depth() == 2 * depth && found.size() == spots.size());
		}
		start(() -> new Lumberjack(trees));
		await(name, byHand ? 2400 * trees : 3000);
		context.takeScreenshot("patch-" + key + "-after");
		if (key.equals("full")) {
			check(name + ": stops with a full bag", () -> result().contains("bag is full"));
			check(name + ": does not count the tree that is left", () -> !result().contains(trees + " of " + trees + " trees"));
			check(name + ": a part of a tree hangs there", () -> logs() > 0 && spots.stream().anyMatch(pos -> server.computeOnServer(s -> !level().getBlockState(pos).is(BlockTags.LOGS))));
			System.out.println("RESULT state " + name + ": has " + carried(stack -> stack.is(ItemTags.LOGS)) + " of " + grown + ", still there " + logs());
			command("clear @a minecraft:cobblestone");
			context.waitTicks(10);
			start(() -> new Lumberjack(trees));
			await(name + ", with room again", 2400 * trees);
		}
		int hits = server.computeOnServer(s -> cut);
		// One can come down from the leaves in the last moment.
		List<Integer> waits = server.computeOnServer(s -> List.copyOf(lying.values()));
		System.out.println("RESULT state " + name + ": cut " + hits + ", has " + carried(stack -> stack.is(ItemTags.LOGS)) + " of " + grown + ", still there " + logs() + ", on the ground " + fallen(105) + ", on leaves " + (fallen(200) - fallen(105)) + ", saplings " + saplings());
		System.out.println("RESULT log bare " + server.computeOnServer(s -> spots.stream().filter(pos -> !level().getBlockState(pos).is(Blocks.SPRUCE_SAPLING)).map(pos -> pos.toShortString() + " " + level().getBlockState(pos).getBlock()).toList())
				+ ", logs at " + server.computeOnServer(s -> BlockPos.betweenClosedStream(LOW, HIGH).filter(pos -> level().getBlockState(pos).is(BlockTags.LOGS)).map(BlockPos::toShortString).limit(12).toList()));
		if (key.equals("high")) {
			check(name + ": says what is left", () -> logs() == 0 || result().contains("too high"));
			check(name + ": did not fall", () -> server.computeOnServer(s -> player().getY() == 101 && player().getHealth() == 20));
			context.runOnClient(client -> GrindWorker.config().treePlugin = false);
			onServer(() -> plugin = Plugin.NONE);
			return;
		}
		check(name + ": nothing of it is left", () -> logs() == 0);
		if (!byHand && grew > 0) check(name + ": cuts one log for each time the server takes some", () -> switch (how) {
			case PATCH, SLOWLY, INTO_BAG -> hits == 1;
			case TREE -> hits == trees;
			default -> hits <= trees * 2;
		});
		System.out.println("RESULT log lying there for " + waits + " ticks");
		check(name + ": no log is left lying near the ground", () -> waits.stream().allMatch(ticks -> ticks <= 100));
		if (carries >= spots.size()) check(name + ": every spot has a sapling", () -> saplings() == spots.size() && planted(spots) == spots.size());
		else check(name + ": only full squares are planted", () -> saplings() == planted(spots) && saplings() >= carries / 4 * 4 && IntStream.range(0, trees).allMatch(i -> planted(spots.subList(i * 4, i * 4 + 4)) % 4 == 0));
		check(name + ": the player is down again and unhurt", () -> server.computeOnServer(s -> player().getY() <= 104 && player().getHealth() == 20));
		check(name + ": it says so if there is no plugin", () -> result().contains("no tree plugin") == (how == Plugin.NONE));
		if (!key.equals("full") && !field) check(name + ": counts every tree", () -> result().contains(trees + " of " + trees + " trees"));
		if (field) check(name + ": the ground is still podzol", () -> server.computeOnServer(s -> spots.stream().allMatch(pos -> level().getBlockState(pos.below()).is(BlockTags.SUPPORTS_VEGETATION))));
		if (fallen(200) > 0) {
			// The leaves are gone later, and then the next job there brings the rest.
			command("fill -12 101 -12 30 120 12 minecraft:air replace #minecraft:leaves");
			command("fill -12 121 -12 30 144 12 minecraft:air replace #minecraft:leaves");
			context.waitTicks(60);
			start(() -> new Lumberjack(1));
			await(name + ", the rest", 900);
		}
		// Logs on the leaves are lost after five minutes, and this one takes longer.
		int lost = key.equals("inner") ? grown / 50 : 0;
		check(name + ": all logs are in the bag", () -> carried(stack -> stack.is(ItemTags.LOGS)) >= grown - lost);
		onServer(() -> plugin = Plugin.NONE);
		context.runOnClient(client -> GrindWorker.config().treePlugin = false);
	}

	private int planted(List<BlockPos> spots) {
		return server.computeOnServer(s -> (int) spots.stream().filter(pos -> level().getBlockState(pos).is(Blocks.SPRUCE_SAPLING)).count());
	}

	/** Log walls are no trees, even with leaves as a hedge. */
	private void house() {
		forest();
		command("fill 4 101 -3 10 104 3 minecraft:oak_log hollow");
		command("fill 3 101 -4 3 101 4 minecraft:oak_leaves[persistent=true]");
		context.waitTicks(5);
		int all = logs();
		give(new ItemStack(Items.DIAMOND_AXE));
		start(() -> new Lumberjack(5));
		await("a log house", 60);
		check("houses are left alone", () -> logs() == all && result().contains("there is no tree"));
	}

	/** A server that puts every leaf back, as in someone else's claim. The logs behind them have to stay. */
	private void claimed() {
		boolean[] claimed = {true};
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> !claimed[0] || !state.is(BlockTags.LEAVES));
		forest();
		grow("oak", new BlockPos(6, 101, 0));
		int all = logs();
		give(new ItemStack(Items.STICK), new ItemStack(Items.DIAMOND_AXE));
		start(() -> new Lumberjack(1));
		await("a tree with leaves that come back", 1500);
		check("cuts what it can get to and moves on", () -> logs() < all && result().contains("1 of 1 tree"));
		claimed[0] = false;
	}

	private void worn() {
		forest();
		grow("oak", new BlockPos(6, 101, 0));
		onServer(() -> {
			ItemStack axe = new ItemStack(Items.IRON_AXE);
			axe.setDamageValue(axe.getMaxDamage() - 12);
			player().getInventory().setItem(0, axe);
		});
		context.waitTicks(5);
		start(() -> new Lumberjack(5));
		await("a tree with a worn axe", 700);
		check("it stops before the axe breaks", () -> result().contains("not about to break") && server.computeOnServer(s -> player().getInventory().getItem(0).getMaxDamage() - player().getInventory().getItem(0).getDamageValue() == 10));
	}
}
