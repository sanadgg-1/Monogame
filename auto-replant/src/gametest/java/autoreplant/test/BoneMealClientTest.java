package autoreplant.test;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Bone meal on new saplings until the next tree stands. */
@SuppressWarnings("UnstableApiUsage")
public final class BoneMealClientTest extends TreeTest {
	@Override
	protected void run() {
		joined(() -> {
			boneMeal("bone meal grows the next big spruce");
			addLag(100);
			boneMeal("bone meal works with 200 ms ping");
		});
	}

	private void boneMeal(String test) {
		plant(Blocks.SPRUCE_LOG, BASE, 2);
		giveSaplings(12, new ItemStack(Items.SPRUCE_SAPLING, 20), new ItemStack(Items.BONE_MEAL, 64));
		stand(0.9, 3.4);
		BASE.forEach(this::mine);
		context.waitTicks(80);
		eventuallyOnServer(1, test + ": keeps it until the key is pressed", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 4 && has(Items.BONE_MEAL) == 64);
		press("key.autoreplant.bonemeal");
		for (int tree = 1; tree <= 2; tree++) {
			int number = tree;
			onServer(() -> {
				for (int y = 1; y < 40; y++) for (BlockPos pos : BlockPos.betweenClosed(TREE.offset(-6, y, -6), TREE.offset(7, y, 7))) level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
				BASE.forEach(pos -> level().setBlockAndUpdate(pos, Blocks.SPRUCE_LOG.defaultBlockState()));
				player().getInventory().setItem(13, new ItemStack(Items.BONE_MEAL, 64));
			});
			context.waitTicks(10);
			BASE.forEach(this::mine);
			eventuallyOnServer(200, test + ", tree " + number, () -> count(BASE, Blocks.SPRUCE_LOG) == 4 && level().getBlockState(TREE.above(5)).is(Blocks.SPRUCE_LOG)
					&& player().getMainHandItem().is(Items.DIAMOND_AXE) && player().getInventory().getItem(13).is(Items.BONE_MEAL) && has(Items.BONE_MEAL) < 64 && has(Items.SPRUCE_SAPLING) == 20 - 4 - 4 * number);
			context.takeScreenshot("grown-" + number);
		}
		onServer(() -> {
			for (int y = 1; y < 40; y++) for (BlockPos pos : BlockPos.betweenClosed(TREE.offset(-6, y, -6), TREE.offset(7, y, 7))) level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			BASE.forEach(pos -> level().setBlockAndUpdate(pos.above(3), Blocks.STONE.defaultBlockState()));
			player().getInventory().setItem(13, new ItemStack(Items.BONE_MEAL, 64));
		});
		context.waitTicks(10);
		BASE.forEach(this::mine);
		context.waitTicks(80);
		eventuallyOnServer(1, test + ": wastes none under a low roof", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 4 && has(Items.BONE_MEAL) == 64);
		press("key.autoreplant.bonemeal");
	}
}
