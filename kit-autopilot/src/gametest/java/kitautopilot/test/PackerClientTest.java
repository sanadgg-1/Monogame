package kitautopilot.test;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;

/** Kit Packer: exactly one kit in, exactly one kit out. */
public final class PackerClientTest extends AutopilotTest {
	private static final BlockPos BOX = new BlockPos(0, 101, 3);
	private static final BlockPos CHEST = new BlockPos(3, 101, 3);

	@Override
	protected void run() {
		joined(() -> {
			packs("packs exactly one kit");
			saysWhatIsMissing();
			keepsOwnGear();
			takes();
			takesSupplies();
			ignoresServerMenus();
			addLag(100);
			packs("packs exactly one kit with 200 ms ping");
		});
	}

	private ItemStack sword() {
		return enchant(enchant(new ItemStack(Items.DIAMOND_SWORD), Enchantments.SHARPNESS, 5), Enchantments.MENDING, 1);
	}

	private static ItemStack potion() {
		return PotionContents.createItemStack(Items.SPLASH_POTION, Potions.STRONG_STRENGTH);
	}

	private void useKit(int wanted) {
		kit(wanted, sword(), new ItemStack(Items.GOLDEN_APPLE, 20), new ItemStack(Items.EXPERIENCE_BOTTLE, 150), new ItemStack(Items.ENDER_PEARL, 16), potion().copyWithCount(3), new ItemStack(Items.TOTEM_OF_UNDYING, 2), new ItemStack(Items.SHULKER_BOX));
	}

	private int in(BlockPos pos, Item item) {
		return ((Container) level().getBlockEntity(pos)).countItem(item);
	}

	private boolean oneKitIn(BlockPos pos) {
		return in(pos, Items.DIAMOND_SWORD) == 1 && in(pos, Items.GOLDEN_APPLE) == 20 && in(pos, Items.EXPERIENCE_BOTTLE) == 150 && in(pos, Items.ENDER_PEARL) == 16 && in(pos, Items.SPLASH_POTION) == 3 && in(pos, Items.TOTEM_OF_UNDYING) == 2
				&& in(pos, Items.DIRT) == 0 && in(pos, Items.SHULKER_BOX) == 0;
	}

	private void packs(String test) {
		useKit(3);
		set(BOX, Blocks.AIR);
		set(BOX, Blocks.SHULKER_BOX);
		give(sword(), sword(), new ItemStack(Items.DIRT, 64), new ItemStack(Items.GOLDEN_APPLE, 64), new ItemStack(Items.EXPERIENCE_BOTTLE, 64), new ItemStack(Items.EXPERIENCE_BOTTLE, 64), new ItemStack(Items.EXPERIENCE_BOTTLE, 64),
				new ItemStack(Items.ENDER_PEARL, 10), new ItemStack(Items.ENDER_PEARL, 10), potion(), potion(), potion(), potion(), new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Items.SHULKER_BOX, 1));
		openContainer(BOX);
		context.takeScreenshot("buttons");
		press("key.kitautopilot.pack");
		eventuallyOnServer(150, test, () -> oneKitIn(BOX) && has(Items.DIAMOND_SWORD) == 1 && has(Items.GOLDEN_APPLE) == 44 && has(Items.EXPERIENCE_BOTTLE) == 42 && has(Items.ENDER_PEARL) == 4 && has(Items.SPLASH_POTION) == 1 && has(Items.DIRT) == 64 && dropped() == 0);
		context.waitTicks(20);
		context.takeScreenshot("packed");
		clickButton("Pack kit");
		context.waitTicks(30);
		eventuallyOnServer(1, test + ", and nothing more the second time", () -> oneKitIn(BOX));
		close();
		check(test + ": the tracker counts it as packed", () -> tracker().packed() == 0 && tracker().plan().lines().values().stream().anyMatch(line -> line.have() > 0));
	}

	private void saysWhatIsMissing() {
		set(BOX, Blocks.AIR);
		set(BOX, Blocks.SHULKER_BOX);
		give(new ItemStack(Items.GOLDEN_APPLE, 15), new ItemStack(Items.ENDER_PEARL, 16));
		openContainer(BOX);
		press("key.kitautopilot.pack");
		context.waitTicks(20);
		context.takeScreenshot("missing");
		eventuallyOnServer(1, "packs what there is", () -> in(BOX, Items.GOLDEN_APPLE) == 15 && in(BOX, Items.ENDER_PEARL) == 16);
		close();
		give(new ItemStack(Items.GOLDEN_APPLE, 64));
		openContainer(BOX);
		press("key.kitautopilot.pack");
		eventuallyOnServer(60, "tops up a half packed box", () -> in(BOX, Items.GOLDEN_APPLE) == 20 && has(Items.GOLDEN_APPLE) == 59);
		close();
	}

	private void keepsOwnGear() {
		set(BOX, Blocks.AIR);
		set(BOX, Blocks.SHULKER_BOX);
		ItemStack used = sword();
		used.setDamageValue(100);
		give(used);
		openContainer(BOX);
		press("key.kitautopilot.pack");
		context.waitTicks(20);
		eventuallyOnServer(1, "keeps used gear with the player", () -> has(Items.DIAMOND_SWORD) == 1);
		close();
	}

	private void takes() {
		set(CHEST, Blocks.CHEST);
		onServer(() -> {
			int slot = 0;
			List<ItemStack> stacks = new ArrayList<>(List.of(sword(), sword(), new ItemStack(Items.GOLDEN_APPLE, 64), new ItemStack(Items.EXPERIENCE_BOTTLE, 64), new ItemStack(Items.EXPERIENCE_BOTTLE, 64), new ItemStack(Items.EXPERIENCE_BOTTLE, 64), new ItemStack(Items.EXPERIENCE_BOTTLE, 64),
					new ItemStack(Items.ENDER_PEARL, 16), new ItemStack(Items.ENDER_PEARL, 16), new ItemStack(Items.DIRT, 64), new ItemStack(Items.SHULKER_BOX), new ItemStack(Items.SHULKER_BOX)));
			for (int i = 0; i < 4; i++) stacks.add(potion());
			for (int i = 0; i < 4; i++) stacks.add(new ItemStack(Items.TOTEM_OF_UNDYING));
			for (ItemStack stack : stacks) put(CHEST, slot++, stack);
		});
		give(new ItemStack(Items.GOLDEN_APPLE, 7));
		openContainer(CHEST);
		clickButton("Take kit");
		eventuallyOnServer(150, "takes exactly one kit", () -> has(Items.DIAMOND_SWORD) == 1 && has(Items.GOLDEN_APPLE) == 20 && has(Items.EXPERIENCE_BOTTLE) == 150 && has(Items.ENDER_PEARL) == 16 && has(Items.SPLASH_POTION) == 3
				&& has(Items.TOTEM_OF_UNDYING) == 2 && has(Items.SHULKER_BOX) == 1 && has(Items.DIRT) == 0 && dropped() == 0);
		close();
	}

	private void takesSupplies() {
		set(CHEST, Blocks.AIR);
		set(CHEST, Blocks.CHEST);
		kit(2, sword());
		onServer(() -> {
			put(CHEST, 0, new ItemStack(Items.EMERALD, 64));
			put(CHEST, 1, new ItemStack(Items.BOOK, 32));
			put(CHEST, 2, new ItemStack(Items.DIRT, 64));
			put(CHEST, 3, book(Enchantments.SHARPNESS, 5));
			put(CHEST, 4, book(Enchantments.LOOTING, 3));
			put(CHEST, 5, new ItemStack(Items.DIAMOND_SWORD));
		});
		give();
		open(CHEST);
		openContainer(CHEST);
		clickButton("Take supplies");
		context.waitTicks(20);
		context.takeScreenshot("supplies");
		eventuallyOnServer(40, "takes what the plan uses", () -> has(book(Enchantments.SHARPNESS, 5)) == 1 && has(book(Enchantments.LOOTING, 3)) == 0 && has(Items.DIRT) == 0 && has(Items.DIAMOND_SWORD) == 1 && has(Items.EMERALD) == 64);
		close();
	}

	private void ignoresServerMenus() {
		useKit(1);
		SimpleContainer shop = new SimpleContainer(27);
		onServer(() -> {
			shop.setItem(0, new ItemStack(Items.GOLDEN_APPLE, 5));
			player().openMenu(new SimpleMenuProvider((id, inventory, any) -> ChestMenu.threeRows(id, inventory, shop), Component.literal("Shop")));
		});
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(5);
		give(new ItemStack(Items.GOLDEN_APPLE, 20));
		press("key.kitautopilot.pack");
		context.waitTicks(10);
		context.takeScreenshot("shop");
		eventuallyOnServer(1, "leaves server menus alone", () -> has(Items.GOLDEN_APPLE) == 20 && shop.countItem(Items.GOLDEN_APPLE) == 5);
		close();
	}
}
