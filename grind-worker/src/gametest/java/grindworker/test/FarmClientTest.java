package grindworker.test;

import grindworker.Farm;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Harvests a field with everything that grows on it. */
@SuppressWarnings("UnstableApiUsage")
public final class FarmClientTest extends WorkerTest {
	private static final BlockPos FROM = new BlockPos(2, 101, -4);
	private static final BlockPos TO = new BlockPos(10, 101, 4);

	@Override
	protected void run() {
		joined(() -> {
			field();
			otherPlants();
			waits();
			nothing();
		});
	}

	private static BlockState grown(Block crop) {
		return ((CropBlock) crop).getStateForAge(((CropBlock) crop).getMaxAge());
	}

	/** Nine by nine with water in the middle, like everybody builds it, and a fence around it. */
	private void field() {
		fresh(0.5, 0.5, -90);
		command("fill 1 101 -5 11 101 5 minecraft:oak_fence");
		command("fill 2 101 -4 10 101 4 minecraft:air");
		command("setblock 1 101 0 minecraft:air");
		onServer(() -> {
			for (BlockPos pos : BlockPos.betweenClosed(FROM, TO)) {
				boolean water = pos.getX() == 6 && pos.getZ() == 0;
				level().setBlock(pos.below(), water ? Blocks.WATER.defaultBlockState() : Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, 7), 18);
				if (water) continue;
				Block crop = pos.getX() < 4 ? Blocks.WHEAT : pos.getX() < 6 ? Blocks.CARROTS : pos.getX() < 8 ? Blocks.POTATOES : Blocks.BEETROOTS;
				level().setBlock(pos, pos.getX() == 10 && pos.getZ() == 4 ? crop.defaultBlockState() : grown(crop), 18);
			}
		});
		command("fill 1 99 -5 11 99 5 minecraft:stone");
		give(new ItemStack(Items.STICK), new ItemStack(Items.WHEAT_SEEDS, 1));
		start(() -> new Farm(false));
		// A server that lags drops things when the player is already at the other end.
		for (int i = 0; i < 2000 && isBusy() && server.computeOnServer(s -> player().getX() < 7.5); i++) context.waitTick();
		command("summon minecraft:item 2.5 101 4.8 {Item:{id:\"minecraft:torchflower_seeds\",count:1}}");
		await("harvesting a field of 80 plants", 4000);
		check("everything ripe is harvested", () -> server.computeOnServer(s -> {
			for (BlockPos pos : BlockPos.betweenClosed(FROM, TO)) if (level().getBlockState(pos).getBlock() instanceof CropBlock crop && crop.isMaxAge(level().getBlockState(pos))) return false;
			return true;
		}));
		check("and planted again, on farmland that is still whole", () -> server.computeOnServer(s -> {
			int planted = 0;
			for (BlockPos pos : BlockPos.betweenClosed(FROM, TO)) if (level().getBlockState(pos).getBlock() instanceof CropBlock && level().getBlockState(pos.below()).is(Blocks.FARMLAND)) planted++;
			return planted >= 79;
		}));
		check("the harvest is in the bag", () -> carried(Items.WHEAT) >= 17 && carried(Items.CARROT) > 17 && carried(Items.POTATO) > 17 && carried(Items.BEETROOT) >= 20 && server.computeOnServer(s -> dropped() <= 3));
		check("what dropped late is fetched too", () -> carried(Items.TORCHFLOWER_SEEDS) == 1);
		check("the plant that was not ripe is left alone", () -> isBlock(new BlockPos(10, 101, 4), Blocks.BEETROOTS));
	}

	private void otherPlants() {
		fresh(0.5, 0.5, -90);
		onServer(() -> {
			for (int z = -4; z <= -2; z++) for (int x = 2; x < 6; x++) {
				level().setBlock(new BlockPos(x, 100, z), Blocks.SOUL_SAND.defaultBlockState(), 18);
				level().setBlock(new BlockPos(x, 101, z), Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, 3), 18);
			}
			for (int x = 2; x < 8; x++) {
				level().setBlock(new BlockPos(x, 100, 3), Blocks.WATER.defaultBlockState(), 18);
				level().setBlock(new BlockPos(x, 100, 4), Blocks.DIRT.defaultBlockState(), 18);
				for (int y = 101; y < 104; y++) level().setBlock(new BlockPos(x, y, 4), Blocks.SUGAR_CANE.defaultBlockState(), 18);
			}
			for (int x = 10; x < 13; x += 2) {
				level().setBlock(new BlockPos(x, 100, 0), Blocks.FARMLAND.defaultBlockState(), 18);
				level().setBlock(new BlockPos(x, 100, 1), Blocks.DIRT.defaultBlockState(), 18);
				level().setBlock(new BlockPos(x, 101, 1), (x == 10 ? Blocks.MELON : Blocks.PUMPKIN).defaultBlockState(), 18);
				level().setBlock(new BlockPos(x, 101, 0), (x == 10 ? Blocks.ATTACHED_MELON_STEM : Blocks.ATTACHED_PUMPKIN_STEM).defaultBlockState().setValue(AttachedStemBlock.FACING, Direction.SOUTH), 18);
			}
			// Somebody's decoration, without a stem.
			level().setBlock(new BlockPos(14, 101, 5), Blocks.PUMPKIN.defaultBlockState(), 18);
		});
		command("fill 1 99 -5 14 99 5 minecraft:stone");
		give(new ItemStack(Items.STICK));
		start(() -> new Farm(false));
		await("harvesting nether wart, sugar cane, a melon and a pumpkin", 1500);
		check("nether wart is planted again", () -> blocks(new BlockPos(2, 101, -4), new BlockPos(5, 101, -2), Blocks.NETHER_WART) == 12 && carried(Items.NETHER_WART) >= 12);
		check("sugar cane keeps its lowest block", () -> blocks(new BlockPos(2, 101, 4), new BlockPos(7, 101, 4), Blocks.SUGAR_CANE) == 6 && blocks(new BlockPos(2, 102, 4), new BlockPos(7, 103, 4), Blocks.SUGAR_CANE) == 0 && carried(Items.SUGAR_CANE) >= 11);
		check("the melon and the pumpkin are harvested, not the decoration", () -> carried(Items.MELON_SLICE) >= 3 && carried(Items.PUMPKIN) == 1 && isBlock(new BlockPos(14, 101, 5), Blocks.PUMPKIN));
	}

	private void waits() {
		fresh(0.5, 0.5, -90);
		command("setblock 3 100 0 minecraft:farmland");
		set(new BlockPos(3, 101, 0), grown(Blocks.WHEAT));
		give(new ItemStack(Items.WHEAT_SEEDS, 5));
		start(() -> new Farm(true));
		context.waitTicks(80);
		check("it waits for the next harvest", () -> isBusy() && carried(Items.WHEAT) == 1);
		set(new BlockPos(3, 101, 0), grown(Blocks.WHEAT));
		eventually("and harvests again", 100, () -> carried(Items.WHEAT) == 2 && isBlock(new BlockPos(3, 101, 0), Blocks.WHEAT));
		press("key.grindworker.menu");
	}

	private void nothing() {
		fresh(0.5, 0.5, -90);
		start(() -> new Farm(false));
		await("a farm without plants", 20);
		check("it says that nothing is ripe", () -> result().contains("nothing is ripe"));
	}
}
