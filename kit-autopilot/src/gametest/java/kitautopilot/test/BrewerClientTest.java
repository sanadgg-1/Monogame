package kitautopilot.test;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;

/** Auto Brewer: from water bottles to splash potions on three stands. */
public final class BrewerClientTest extends AutopilotTest {
	private static final List<BlockPos> STANDS = List.of(new BlockPos(-1, 101, 3), new BlockPos(0, 101, 3), new BlockPos(1, 101, 3));

	@Override
	protected void run() {
		joined(() -> {
			STANDS.forEach(pos -> set(pos, Blocks.BREWING_STAND));
			ordinaryVisit();
			missingIngredient();
			brewsAll();
			sneakStops();
		});
	}

	private static ItemStack potion(Item item, Holder<Potion> potion, int count) {
		return PotionContents.createItemStack(item, potion).copyWithCount(count);
	}

	private void click() {
		onServer(() -> player().teleportTo(0.5, 101, 0.5));
		context.waitTicks(10);
		context.getInput().lookAt(STANDS.get(1));
		context.waitTicks(2);
		use();
	}

	private void ordinaryVisit() {
		kit(1, new ItemStack(Items.GOLDEN_APPLE));
		give(new ItemStack(Items.BLAZE_POWDER, 5));
		click();
		context.waitTicks(20);
		check("a stand stays open when nothing is to brew", () -> screenName().equals("BrewingStandScreen"));
		close();
	}

	private void missingIngredient() {
		kit(3, potion(Items.POTION, Potions.AWKWARD, 1));
		give(potion(Items.POTION, Potions.WATER, 1), potion(Items.POTION, Potions.WATER, 1), new ItemStack(Items.BLAZE_POWDER, 5));
		click();
		context.waitTicks(20);
		context.takeScreenshot("missing-ingredient");
		eventuallyOnServer(1, "says what is missing and takes nothing", () -> has(Items.POTION) == 2 && has(Items.BLAZE_POWDER) == 5);
		close();
	}

	private void brewsAll() {
		kit(7, potion(Items.SPLASH_POTION, Potions.STRONG_SWIFTNESS, 1));
		ItemStack[] items = new ItemStack[14];
		for (int i = 0; i < 9; i++) items[i] = potion(Items.POTION, Potions.WATER, 1);
		items[9] = new ItemStack(Items.NETHER_WART, 10);
		items[10] = new ItemStack(Items.SUGAR, 10);
		items[11] = new ItemStack(Items.GLOWSTONE_DUST, 10);
		items[12] = new ItemStack(Items.GUNPOWDER, 10);
		items[13] = new ItemStack(Items.BLAZE_POWDER, 10);
		give(items);
		long start = System.nanoTime();
		click();
		context.waitTicks(60);
		context.takeScreenshot("brewing");
		eventuallyOnServer(1, "fills all three stands", () -> has(Items.POTION) == 0 && has(Items.NETHER_WART) == 7 && has(Items.BLAZE_POWDER) == 7);
		eventuallyOnServer(2400, "brews nine splash potions of Swiftness II", () -> has(Items.SPLASH_POTION) == 9 && has(potion(Items.SPLASH_POTION, Potions.STRONG_SWIFTNESS, 1)) == 9
				&& has(Items.NETHER_WART) == 7 && has(Items.SUGAR) == 7 && has(Items.GLOWSTONE_DUST) == 7 && has(Items.GUNPOWDER) == 7 && dropped() == 0);
		System.out.println("RESULT timing brewed in " + (System.nanoTime() - start) / 1_000_000 + " ms");
		context.waitTicks(40);
		check("closes the stands and stops when done", () -> screenName().isEmpty());
		context.takeScreenshot("brewed");
	}

	private void sneakStops() {
		kit(20, potion(Items.POTION, Potions.AWKWARD, 1));
		give(potion(Items.POTION, Potions.WATER, 1), potion(Items.POTION, Potions.WATER, 1), potion(Items.POTION, Potions.WATER, 1), new ItemStack(Items.NETHER_WART, 5), new ItemStack(Items.BLAZE_POWDER, 5));
		click();
		context.waitTicks(40);
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(5);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(420);
		eventuallyOnServer(1, "sneaking stops it", () -> has(Items.POTION) == 0 && STANDS.stream().mapToInt(pos -> ((Container) level().getBlockEntity(pos)).countItem(Items.POTION)).sum() == 3);
	}
}
