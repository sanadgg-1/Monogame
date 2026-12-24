package grindworker.test;

import grindworker.Lumberjack;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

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
			house();
			worn();
			claimed();
		});
	}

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
