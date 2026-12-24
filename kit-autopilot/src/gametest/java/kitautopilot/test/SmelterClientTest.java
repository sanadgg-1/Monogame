package kitautopilot.test;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;

/** Auto Smelter with a furnace, a blast furnace and a smoker next to each other. */
public final class SmelterClientTest extends AutopilotTest {
	private static final BlockPos FURNACE = new BlockPos(0, 101, 3);
	private static final BlockPos SECOND = new BlockPos(1, 101, 3);
	private static final BlockPos BLAST = new BlockPos(-1, 101, 3);

	@Override
	protected void run() {
		joined(() -> {
			together();
			outOfFuel();
			othersThings();
			leavesAlone();
		});
	}

	private void fresh(Block furnace, Block second, Block blast) {
		for (BlockPos pos : new BlockPos[] {FURNACE, SECOND, BLAST}) onServer(() -> level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
		set(FURNACE, furnace);
		set(SECOND, second);
		set(BLAST, blast);
	}

	private void click() {
		aim(FURNACE);
		use();
	}

	private void together() {
		fresh(Blocks.FURNACE, Blocks.FURNACE, Blocks.BLAST_FURNACE);
		kit(1, new ItemStack(Items.GLASS, 10), new ItemStack(Items.IRON_INGOT, 6));
		give(new ItemStack(Items.SAND, 64), new ItemStack(Items.RAW_IRON, 20), new ItemStack(Items.COAL, 10));
		click();
		context.waitTicks(60);
		context.takeScreenshot("smelting");
		eventually("smelts glass and iron in three furnaces", 3000, () -> server.computeOnServer(s -> has(Items.GLASS) == 10 && has(Items.IRON_INGOT) == 6 && has(Items.SAND) == 54 && has(Items.RAW_IRON) == 14 && has(Items.COAL) == 7 && dropped() == 0));
		context.waitTicks(100);
		check("it stops when the plan has everything", () -> screenName().isEmpty() && carried(Items.SAND) == 54);
	}

	private void outOfFuel() {
		fresh(Blocks.BLAST_FURNACE, Blocks.AIR, Blocks.AIR);
		kit(1, new ItemStack(Items.IRON_INGOT, 10));
		give(new ItemStack(Items.RAW_IRON, 64));
		click();
		context.waitTicks(30);
		check("without fuel it leaves the furnace open", () -> screenName().equals("BlastFurnaceScreen") && carried(Items.RAW_IRON) == 64);
		close();
		give(new ItemStack(Items.RAW_IRON, 64), new ItemStack(Items.CHARCOAL, 1));
		click();
		eventually("smelts as far as the fuel goes", 1000, () -> carried(Items.IRON_INGOT) == 8);
		context.waitTicks(40);
		eventuallyOnServer(60, "and keeps the rest", () -> dropped() == 0 && has(Items.IRON_INGOT) + has(Items.RAW_IRON) == 64);
		close();
	}

	private void othersThings() {
		fresh(Blocks.FURNACE, Blocks.AIR, Blocks.AIR);
		onServer(() -> put(FURNACE, 2, new ItemStack(Items.COOKED_BEEF, 5)));
		kit(1, new ItemStack(Items.GLASS, 10));
		give(new ItemStack(Items.SAND, 64), new ItemStack(Items.COAL, 5));
		click();
		context.waitTicks(30);
		check("leaves a furnace with other things in it alone", () -> screenName().equals("FurnaceScreen") && carried(Items.COOKED_BEEF) == 0 && carried(Items.SAND) == 64);
		close();
	}

	private void leavesAlone() {
		fresh(Blocks.FURNACE, Blocks.AIR, Blocks.AIR);
		kit(1, new ItemStack(Items.GOLDEN_APPLE));
		give(new ItemStack(Items.SAND, 64), new ItemStack(Items.COAL, 5));
		click();
		context.waitTicks(30);
		check("the furnace stays open when nothing has to be smelted", () -> screenName().equals("FurnaceScreen") && carried(Items.SAND) == 64);
		close();
	}
}
