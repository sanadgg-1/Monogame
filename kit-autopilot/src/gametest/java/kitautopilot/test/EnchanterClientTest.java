package kitautopilot.test;

import kittracker.Things;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;

/** Auto Enchanter at a table with and without enough bookshelves. */
public final class EnchanterClientTest extends AutopilotTest {
	private static final BlockPos TABLE = new BlockPos(0, 101, 5);

	@Override
	protected void run() {
		joined(() -> {
			set(TABLE, Blocks.ENCHANTING_TABLE);
			tooFewShelves();
			command("fill -2 101 7 2 102 7 minecraft:bookshelf");
			command("fill -2 101 3 -2 102 7 minecraft:bookshelf");
			command("fill 2 101 3 2 102 7 minecraft:bookshelf");
			wholeStack("enchants every clean piece at level 30");
			takesTheRightHint();
			levelsRunOut();
			books();
			leavesAlone();
			addLag(100);
			wholeStack("enchants every piece with 200 ms ping");
		});
	}

	private void click() {
		close();
		aim(TABLE);
		use();
	}

	/** Call on the server only. */
	private int enchanted() {
		return (int) player().getInventory().getNonEquipmentItems().stream().filter(stack -> !stack.isEmpty() && !Things.enchants(stack).isEmpty()).count();
	}

	private void tooFewShelves() {
		kit(1);
		give(new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Items.LAPIS_LAZULI, 20));
		levels(60);
		click();
		context.waitTicks(30);
		context.takeScreenshot("few-bookshelves");
		eventuallyOnServer(1, "takes no weak offer without 15 bookshelves", () -> enchanted() == 0 && has(Items.DIAMOND_CHESTPLATE) == 1 && player().experienceLevel == 60 && dropped() == 0);
		close();
	}

	private void wholeStack(String test) {
		kit(1);
		give(new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS), new ItemStack(Items.DIAMOND_SWORD),
				new ItemStack(Items.NETHERITE_PICKAXE), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.LAPIS_LAZULI, 10), new ItemStack(Items.LAPIS_LAZULI, 10));
		levels(100);
		click();
		eventually(test, 800, () -> server.computeOnServer(s -> enchanted() == 6 && has(Items.IRON_SWORD) == 1 && has(Items.LAPIS_LAZULI) == 2 && player().experienceLevel == 100 - 18 && dropped() == 0) && screenName().isEmpty());
	}

	private void takesTheRightHint() {
		kit(1, enchant(new ItemStack(Items.DIAMOND_PICKAXE), Enchantments.EFFICIENCY, 1), enchant(enchant(new ItemStack(Items.DIAMOND_SWORD), Enchantments.SHARPNESS, 1), Enchantments.UNBREAKING, 1));
		give(new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.LAPIS_LAZULI, 3));
		levels(30);
		click();
		eventuallyOnServer(300, "looks at every piece before it spends the levels", () -> enchanted() == 1 && player().experienceLevel == 27 && has(Items.LAPIS_LAZULI) == 0 && dropped() == 0
				&& has(Items.DIAMOND_HELMET) + has(Items.DIAMOND_PICKAXE) + has(Items.DIAMOND_SWORD) == 3);
		close();
	}

	private void levelsRunOut() {
		kit(1);
		give(new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.LAPIS_LAZULI, 20));
		levels(34);
		click();
		eventually("stops when the level is under 30", 300, () -> server.computeOnServer(s -> enchanted() == 2 && player().experienceLevel == 28 && has(Items.LAPIS_LAZULI) == 14 && dropped() == 0) && screenName().isEmpty());
		context.takeScreenshot("levels-ran-out");
		click();
		context.waitTicks(20);
		check("under level 30 the table stays open to use by hand", () -> screenName().equals("EnchantmentScreen") && server.computeOnServer(s -> enchanted() == 2));
		close();
	}

	private void books() {
		kit(1);
		context.runOnClient(client -> setBooks(true));
		give(new ItemStack(Items.BOOK, 3), new ItemStack(Items.LAPIS_LAZULI, 9));
		levels(60);
		click();
		eventuallyOnServer(300, "enchants books when that is switched on", () -> has(Items.ENCHANTED_BOOK) == 3 && has(Items.BOOK) == 0 && dropped() == 0);
		context.waitTicks(5);
		close();
		context.runOnClient(client -> setBooks(false));
		give(new ItemStack(Items.BOOK, 3), new ItemStack(Items.LAPIS_LAZULI, 9));
		click();
		context.waitTicks(20);
		check("and leaves them alone otherwise", () -> carried(Items.BOOK) == 3);
		close();
	}

	private static void setBooks(boolean on) {
		try {
			var config = Class.forName("kitautopilot.KitAutopilot").getDeclaredMethod("config");
			config.setAccessible(true);
			var field = config.getReturnType().getDeclaredField("enchantBooks");
			field.setAccessible(true);
			field.setBoolean(config.invoke(null), on);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private void leavesAlone() {
		kit(1);
		give(new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.LAPIS_LAZULI, 9));
		levels(60);
		aim(TABLE);
		useSneaking();
		check("sneaking opens the table to use by hand", () -> screenName().equals("EnchantmentScreen") && server.computeOnServer(s -> enchanted() == 0));
		close();
	}
}
