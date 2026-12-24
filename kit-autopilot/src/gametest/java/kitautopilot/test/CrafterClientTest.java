package kitautopilot.test;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Auto Crafter at a real crafting table. */
public final class CrafterClientTest extends AutopilotTest {
	private static final BlockPos TABLE = new BlockPos(0, 101, 3);

	@Override
	protected void run() {
		joined(() -> {
			set(TABLE, Blocks.CRAFTING_TABLE);
			goldenApples("crafts exactly the golden apples that are missing");
			inSteps();
			sticksForLadders();
			leavesAlone();
			addLag(100);
			goldenApples("crafts golden apples with 200 ms ping");
		});
	}

	private void click() {
		close();
		aim(TABLE);
		use();
	}

	private void goldenApples(String test) {
		kit(5, new ItemStack(Items.GOLDEN_APPLE, 5));
		give(new ItemStack(Items.GOLD_INGOT, 64), new ItemStack(Items.GOLD_INGOT, 64), new ItemStack(Items.GOLD_INGOT, 64), new ItemStack(Items.GOLD_INGOT, 64), new ItemStack(Items.APPLE, 40), new ItemStack(Items.GOLDEN_APPLE, 2));
		click();
		eventually(test, 300, () -> server.computeOnServer(s -> has(Items.GOLDEN_APPLE) == 25 && has(Items.GOLD_INGOT) == 256 - 23 * 8 && has(Items.APPLE) == 17 && dropped() == 0) && screenName().isEmpty());
	}

	/** Planks, a chest and a shulker box out of raw materials. */
	private void inSteps() {
		kit(3, new ItemStack(Items.SHULKER_BOX));
		give(new ItemStack(Items.OAK_LOG, 6), new ItemStack(Items.SHULKER_SHELL, 7));
		click();
		eventually("crafts planks, chests and shulker boxes after each other", 300, () -> server.computeOnServer(s -> has(Items.SHULKER_BOX) == 3 && has(Items.SHULKER_SHELL) == 1 && has(Items.OAK_LOG) == 0
				&& has(Items.OAK_PLANKS) == 0 && dropped() == 0) && screenName().isEmpty());
	}

	/** The plan sells sticks for emeralds too, but only the ones for the ladders are crafted here. */
	private void sticksForLadders() {
		kit(1, new ItemStack(Items.TNT, 3), new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Items.LADDER, 6));
		give(new ItemStack(Items.SAND, 20), new ItemStack(Items.GUNPOWDER, 20), new ItemStack(Items.SPRUCE_PLANKS, 64));
		click();
		eventually("crafts only what the kits use, nothing to sell", 300, () -> server.computeOnServer(s -> has(Items.TNT) == 3 && has(Items.LADDER) == 6 && has(Items.SPRUCE_PLANKS) == 56 && has(Items.STICK) == 2
				&& has(Items.SAND) == 8 && has(Items.GUNPOWDER) == 5 && dropped() == 0) && screenName().isEmpty());
	}

	private void leavesAlone() {
		kit(1, new ItemStack(Items.GOLDEN_APPLE, 5));
		give(new ItemStack(Items.GOLD_INGOT, 7), new ItemStack(Items.APPLE, 4));
		click();
		context.waitTicks(20);
		check("the table stays open when something is missing", () -> screenName().equals("CraftingScreen") && carried(Items.GOLD_INGOT) == 7);
		close();
		give(new ItemStack(Items.GOLD_INGOT, 64), new ItemStack(Items.APPLE, 4));
		aim(TABLE);
		useSneaking();
		check("sneaking opens the table to craft by hand", () -> screenName().equals("CraftingScreen") && carried(Items.GOLD_INGOT) == 64);
		close();
	}
}
