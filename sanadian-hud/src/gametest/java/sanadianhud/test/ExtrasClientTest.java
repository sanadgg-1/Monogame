package sanadianhud.test;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import sanadianhud.Module;
import sanadianhud.SanadianHud;

/** Sorting, moving, locked slots, finding, refill and shulker previews. */
@SuppressWarnings("UnstableApiUsage")
public final class ExtrasClientTest extends HudTest {
	private static final BlockPos CHEST = new BlockPos(0, 101, 3);
	private static final List<Item> THINGS = List.of(Items.STONE, Items.OAK_LOG, Items.STICK, Items.DIAMOND, Items.ENDER_PEARL, Items.EGG, Items.DIAMOND_SWORD, Items.GOLDEN_APPLE, Items.ARROW);

	@Override
	protected void run() {
		joined(() -> {
			size(1280, 720, 3);
			sorting();
			moving();
			locks();
			finder();
			refill();
			strictServer();
			preview();
			fakeMenu();
			addLag(100);
			slowServer();
		});
	}

	// Helpers

	private void chest(boolean large) {
		clearChest();
		onServer(() -> {
			var chest = Blocks.CHEST.defaultBlockState();
			level().setBlock(CHEST, large ? chest.setValue(ChestBlock.TYPE, ChestType.RIGHT) : chest, 18);
			if (large) level().setBlock(CHEST.west(), chest.setValue(ChestBlock.TYPE, ChestType.LEFT), 18);
		});
		context.waitTicks(5);
	}

	/** Takes the chest away without spilling what is in it. */
	private void clearChest() {
		onServer(() -> {
			for (BlockPos pos : List.of(CHEST, CHEST.west())) {
				if (level().getBlockEntity(pos) instanceof Container chest) chest.clearContent();
				level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			}
		});
	}

	private Container stored() {
		return ChestBlock.getContainer((ChestBlock) Blocks.CHEST, level().getBlockState(CHEST), level(), CHEST, true);
	}

	private void fill(long seed) {
		onServer(() -> {
			Random random = new Random(seed);
			Container chest = stored();
			for (int i = 0; i < chest.getContainerSize(); i++) {
				if (random.nextInt(5) == 0) {
					chest.setItem(i, ItemStack.EMPTY);
					continue;
				}
				ItemStack stack = new ItemStack(THINGS.get(random.nextInt(THINGS.size())));
				if (stack.isDamageableItem()) stack.setDamageValue(random.nextInt(3) * 100);
				else stack.setCount(random.nextInt(3) == 0 ? stack.getMaxStackSize() : 1 + random.nextInt(stack.getMaxStackSize()));
				chest.setItem(i, stack);
			}
		});
	}

	private List<ItemStack> contents() {
		return server.computeOnServer(s -> {
			Container chest = stored();
			return IntStream.range(0, chest.getContainerSize()).mapToObj(i -> chest.getItem(i).copy()).toList();
		});
	}

	private static Map<String, Integer> totals(List<ItemStack> stacks) {
		Map<String, Integer> totals = new TreeMap<>();
		for (ItemStack stack : stacks) if (!stack.isEmpty()) totals.merge(stack.getItem() + "/" + stack.getDamageValue(), stack.getCount(), Integer::sum);
		return totals;
	}

	/** Same kinds together, no gaps, and at most one stack of a kind that is not full. */
	private static boolean isSorted(List<ItemStack> stacks) {
		for (int i = 1; i < stacks.size(); i++) {
			ItemStack before = stacks.get(i - 1);
			ItemStack stack = stacks.get(i);
			if (stack.isEmpty()) continue;
			if (before.isEmpty()) return false;
			int order = Integer.compare(BuiltInRegistries.ITEM.getId(before.getItem()), BuiltInRegistries.ITEM.getId(stack.getItem()));
			if (order > 0) return false;
			if (ItemStack.isSameItemSameComponents(before, stack) && before.getCount() < before.getMaxStackSize()) return false;
		}
		return true;
	}

	private AbstractContainerScreen<?> screen() {
		return (AbstractContainerScreen<?>) Minecraft.getInstance().gui.screen();
	}

	private void hoverSlot(int index) {
		double[] at = context.computeOnClient(client -> {
			Slot slot = screen().getMenu().slots.get(index);
			return new double[] {screen().leftPos + slot.x + 8, screen().topPos + slot.y + 8};
		});
		moveTo(at[0], at[1]);
		context.waitTicks(2);
	}

	private void clickSlot(int index, int button) {
		hoverSlot(index);
		context.getInput().pressMouse(button);
		context.waitTicks(3);
	}

	private void clickSlotWith(int modifiers, int index) {
		hoverSlot(index);
		mouseWith(modifiers, InputConstants.MOUSE_BUTTON_LEFT, true);
		mouseWith(modifiers, InputConstants.MOUSE_BUTTON_LEFT, false);
	}

	/** One of the small buttons, counted from the right. */
	private void clickRow(boolean own, int fromRight) {
		double[] at = context.computeOnClient(client -> {
			Slot first = screen().getMenu().slots.stream().filter(slot -> own == (slot.container == client.player.getInventory()) && (!own || slot.getContainerSlot() == 9)).findFirst().orElseThrow();
			return new double[] {screen().leftPos + screen().imageWidth - 12 - fromRight * 11, screen().topPos + first.y - 7};
		});
		clickAt(at[0], at[1]);
		context.waitTicks(3);
	}

	private boolean cursorEmpty() {
		return server.computeOnServer(s -> player().containerMenu.getCarried().isEmpty());
	}

	private String overlay() {
		return context.computeOnClient(client -> client.gui.hud.overlayMessageString == null ? "" : client.gui.hud.overlayMessageString.getString());
	}

	// Steps

	private void sorting() {
		give();
		for (boolean large : List.of(false, true)) {
			chest(large);
			for (int seed = 0; seed < 4; seed++) {
				fill(seed + (large ? 100 : 0));
				Map<String, Integer> before = totals(contents());
				openContainer(CHEST);
				if (seed == 0) shot(large ? "chest-large" : "chest-buttons");
				if (seed == 0) hoverSlot(4);
				if (seed == 0) context.getInput().pressKey(InputConstants.KEY_R);
				else if (seed == 1) clickRow(false, 0);
				else clickSlot(4, InputConstants.MOUSE_BUTTON_MIDDLE);
				String name = (large ? "large chest" : "chest") + " " + seed;
				eventually("a " + name + " gets sorted", 60, () -> isSorted(contents()));
				check("nothing gets lost in " + name, () -> totals(contents()).equals(before) && cursorEmpty() && carried(stack -> true) == 0);
				if (seed == 0) shot(large ? "chest-large-sorted" : "chest-sorted");
				close();
			}
		}
		give(new ItemStack(Items.DIAMOND_SWORD), ItemStack.EMPTY, new ItemStack(Items.STICK, 5));
		onServer(() -> {
			player().getInventory().setItem(20, new ItemStack(Items.STICK, 10));
			player().getInventory().setItem(30, new ItemStack(Items.STICK, 60));
			player().getInventory().setItem(12, new ItemStack(Items.STONE, 7));
		});
		context.waitTicks(5);
		context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
		context.waitTicks(3);
		context.getInput().pressKey(InputConstants.KEY_R);
		eventually("R sorts the inventory, and leaves the hotbar", 40, () -> server.computeOnServer(s -> {
			var inventory = player().getInventory();
			return inventory.getItem(9).is(Items.STONE) && inventory.getItem(10).getCount() == 64 && inventory.getItem(11).getCount() == 6 && inventory.getItem(0).is(Items.DIAMOND_SWORD) && inventory.getItem(2).getCount() == 5;
		}));
		shot("inventory-buttons");
		close();
	}

	private void moving() {
		chest(false);
		onServer(() -> {
			put(CHEST, 0, new ItemStack(Items.DIAMOND, 3));
			put(CHEST, 5, new ItemStack(Items.STICK, 30));
		});
		give(new ItemStack(Items.DIAMOND, 1));
		onServer(() -> {
			player().getInventory().setItem(9, new ItemStack(Items.STICK, 40));
			player().getInventory().setItem(15, new ItemStack(Items.OAK_LOG, 12));
			player().getInventory().setItem(16, new ItemStack(Items.STICK, 9));
		});
		context.waitTicks(5);
		openContainer(CHEST);
		clickRow(true, 2);
		eventually("store matching takes only what is in the chest", 20, () -> carried(Items.STICK) == 0 && carried(Items.OAK_LOG) == 12 && carried(Items.DIAMOND) == 1 && totals(contents()).get("minecraft:stick/0") == 79);
		clickRow(false, 2);
		eventually("take matching takes what you carry, also in the hotbar", 20, () -> carried(Items.DIAMOND) == 4 && carried(Items.STICK) == 0);
		clickRow(true, 1);
		eventually("store everything leaves the hotbar", 20, () -> carried(Items.OAK_LOG) == 0 && carried(Items.DIAMOND) == 4);
		clickRow(false, 1);
		eventually("take everything empties the chest", 20, () -> totals(contents()).isEmpty() && carried(Items.STICK) == 79);
		close();

		give();
		onServer(() -> IntStream.range(0, 9).forEach(i -> put(CHEST, i, new ItemStack(THINGS.get(i)))));
		context.waitTicks(3);
		openContainer(CHEST);
		hoverSlot(0);
		mouseWith(InputConstants.MOD_SHIFT, InputConstants.MOUSE_BUTTON_LEFT, true);
		for (int i = 1; i < 6; i++) hoverSlot(i);
		mouseWith(InputConstants.MOD_SHIFT, InputConstants.MOUSE_BUTTON_LEFT, false);
		eventually("holding Shift and swiping moves every stack on the way", 20, () -> totals(contents()).size() == 3 && carried(stack -> true) == 6);
		close();
	}

	private void locks() {
		chest(false);
		give(enchant(new ItemStack(Items.DIAMOND_PICKAXE), Enchantments.EFFICIENCY, 5), new ItemStack(Items.STONE, 20));
		onServer(() -> {
			player().getInventory().setItem(9, new ItemStack(Items.DIAMOND, 5));
			player().getInventory().setItem(10, new ItemStack(Items.STICK, 5));
		});
		context.waitTicks(5);
		openContainer(CHEST);
		clickSlotWith(InputConstants.MOD_ALT, 27);
		check("Alt and a click lock a slot", () -> context.computeOnClient(client -> SanadianHud.features().locks.isLocked(9)) && carried(Items.DIAMOND) == 5);
		clickRow(true, 1);
		eventually("a locked slot is not stored", 20, () -> carried(Items.STICK) == 0 && carried(Items.DIAMOND) == 5);
		clickSlotWith(InputConstants.MOD_SHIFT, 27);
		clickSlot(27, InputConstants.MOUSE_BUTTON_LEFT);
		hoverSlot(27);
		context.getInput().pressKey(options -> options.keyDrop);
		context.waitTicks(5);
		check("a locked slot cannot be moved or dropped", () -> carried(Items.DIAMOND) == 5 && cursorEmpty());
		shot("locked");
		clickSlotWith(InputConstants.MOD_ALT, 27);
		check("the same unlocks it", () -> context.computeOnClient(client -> !SanadianHud.features().locks.isLocked(9)));
		close();

		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyDrop);
		context.waitTicks(5);
		check("gear is not dropped at the first press", () -> carried(Items.DIAMOND_PICKAXE) == 1 && overlay().startsWith("Press again to drop"));
		shot("drop-question");
		context.waitTicks(40);
		context.getInput().pressKey(options -> options.keyDrop);
		context.getInput().pressKey(options -> options.keyDrop);
		eventually("the second press drops it", 20, () -> carried(Items.DIAMOND_PICKAXE) == 0);
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(1));
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyDrop);
		eventually("blocks drop at once", 20, () -> carried(Items.STONE) == 19);
		command("kill @e[type=item]");
	}

	private void finder() {
		chest(false);
		onServer(() -> {
			put(CHEST, 0, new ItemStack(Items.DIAMOND, 3));
			put(CHEST, 2, book(Enchantments.MENDING, 1));
			put(CHEST, 9, shulker());
			put(CHEST, 14, new ItemStack(Items.OAK_LOG, 30));
		});
		give(new ItemStack(Items.DIAMOND_SWORD));
		openContainer(CHEST);
		pressWith(InputConstants.MOD_CONTROL, InputConstants.KEY_F);
		context.getInput().typeChars("diamond");
		context.waitTicks(3);
		shot("find-diamond");
		context.getInput().pressKey(InputConstants.KEY_E);
		context.getInput().pressKey(InputConstants.KEY_R);
		context.waitTicks(3);
		check("letters do not close the chest or sort it", () -> !screenName().isEmpty() && contents().get(14).is(Items.OAK_LOG));
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(2);
		check("Escape closes the search first", () -> !screenName().isEmpty());
		clickRow(false, 3);
		context.getInput().typeChars("mending");
		shot("find-mending");
		close();
	}

	private ItemStack shulker() {
		ItemStack box = new ItemStack(Items.DYED_SHULKER_BOX.purple());
		List<ItemStack> inside = new ArrayList<>(List.of(enchant(new ItemStack(Items.NETHERITE_HELMET), Enchantments.PROTECTION, 4), new ItemStack(Items.DIAMOND_CHESTPLATE), ItemStack.EMPTY, new ItemStack(Items.GOLDEN_APPLE, 64), new ItemStack(Items.GOLDEN_APPLE, 40), new ItemStack(Items.ENDER_PEARL, 16)));
		while (inside.size() < 20) inside.add(ItemStack.EMPTY);
		inside.add(new ItemStack(Items.TOTEM_OF_UNDYING));
		while (inside.size() < 27) inside.add(ItemStack.EMPTY);
		box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(inside));
		return box;
	}

	private void refill() {
		give(new ItemStack(Items.STONE, 1), new ItemStack(Items.TOTEM_OF_UNDYING));
		onServer(() -> {
			player().getInventory().setItem(20, new ItemStack(Items.STONE, 30));
			player().getInventory().setItem(21, new ItemStack(Items.STONE, 50));
			player().getInventory().setItem(22, new ItemStack(Items.IRON_PICKAXE));
		});
		clearChest();
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
		context.waitTicks(5);
		aim(new BlockPos(0, 100, 3));
		use();
		eventually("the fullest stack comes next when the last block is placed", 20, () -> server.computeOnServer(s -> player().getInventory().getItem(0).getCount() == 50 && player().getInventory().getItem(21).isEmpty()));
		context.getInput().holdKey(InputConstants.KEY_LCONTROL);
		context.getInput().pressKey(options -> options.keyDrop);
		context.getInput().releaseKey(InputConstants.KEY_LCONTROL);
		context.waitTicks(10);
		check("a stack that you throw away is not replaced", () -> server.computeOnServer(s -> player().getInventory().getItem(0).isEmpty() && player().getInventory().getItem(20).getCount() == 30));

		onServer(() -> {
			ItemStack worn = new ItemStack(Items.STONE_PICKAXE);
			worn.setDamageValue(worn.getMaxDamage() - 1);
			player().getInventory().setItem(0, worn);
		});
		context.waitTicks(5);
		aim(new BlockPos(0, 100, 3));
		context.getInput().holdKey(options -> options.keyAttack);
		eventually("another pickaxe comes when one breaks", 100, () -> server.computeOnServer(s -> player().getInventory().getItem(0).is(Items.IRON_PICKAXE)));
		context.getInput().releaseKey(options -> options.keyAttack);
		command("kill @e[type=item]");
	}

	/** As if the address in the server list was a different one. */
	private void address(String address) {
		context.runOnClient(client -> client.getCurrentServer().ip = address);
		context.waitTicks(2);
	}

	private void strictServer() {
		String real = context.computeOnClient(client -> client.getCurrentServer().ip);
		address("eu.DonutSMP.net:25565");
		give(new ItemStack(Items.STONE, 1));
		onServer(() -> {
			player().getInventory().setItem(20, new ItemStack(Items.STONE, 30));
			player().getInventory().setItem(30, new ItemStack(Items.DIRT, 3));
		});
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
		context.waitTicks(5);
		aim(new BlockPos(2, 100, 3));
		use();
		context.waitTicks(10);
		check("no refill on a server that bans clicking mods", () -> server.computeOnServer(s -> player().getInventory().getItem(0).isEmpty() && player().getInventory().getItem(20).getCount() == 30));
		context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
		context.waitTicks(3);
		context.getInput().pressKey(InputConstants.KEY_R);
		context.waitTicks(10);
		check("no sorting there either", () -> server.computeOnServer(s -> player().getInventory().getItem(20).getCount() == 30 && player().getInventory().getItem(30).getCount() == 3));
		shot("strict-server");
		((Module) group("strict")).on = false;
		context.getInput().pressKey(InputConstants.KEY_R);
		eventually("both work there after the player allows it", 20, () -> server.computeOnServer(s -> player().getInventory().getItem(9).getCount() > 0 && player().getInventory().getItem(20).isEmpty()));
		((Module) group("strict")).on = true;
		close();
		address(real);
		clearChest();
	}

	private void preview() {
		ItemStack[] boxes = new ItemStack[1];
		onServer(() -> boxes[0] = shulker());
		ItemStack sword = enchant(enchant(enchant(new ItemStack(Items.DIAMOND_SWORD), Enchantments.SHARPNESS, 5), Enchantments.LOOTING, 2), Enchantments.UNBREAKING, 3);
		sword.set(DataComponents.REPAIR_COST, 7);
		sword.setDamageValue(1400);
		give(boxes[0], sword, new ItemStack(Items.COOKED_BEEF, 5), new ItemStack(Items.ENDER_CHEST));
		context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
		context.waitTicks(3);
		for (int i = 0; i < 3; i++) {
			hoverSlot(36 + i);
			shot(List.of("preview-shulker", "facts-sword", "facts-food").get(i));
		}
		set("preview", "layout", "Totals");
		hoverSlot(36);
		shot("preview-totals");
		set("preview", "layout", "Slots");
		check("the tooltip has a picture instead of the list", () -> context.computeOnClient(client -> {
			ItemStack box = client.player.getInventory().getItem(0);
			return box.getTooltipImage().isPresent() && net.minecraft.client.gui.screens.Screen.getTooltipFromItem(client, box).size() == 1;
		}));
		context.runOnClient(client -> ((Module) group("preview")).on = false);
		check("without it the game's own list is back", () -> context.computeOnClient(client -> {
			ItemStack box = client.player.getInventory().getItem(0);
			return box.getTooltipImage().isEmpty() && net.minecraft.client.gui.screens.Screen.getTooltipFromItem(client, box).size() > 4;
		}));
		context.runOnClient(client -> ((Module) group("preview")).on = true);
		close();

		onServer(() -> {
			level().setBlockAndUpdate(CHEST, Blocks.ENDER_CHEST.defaultBlockState());
			player().getEnderChestInventory().setItem(4, new ItemStack(Items.NETHERITE_INGOT, 12));
		});
		context.waitTicks(5);
		openContainer(CHEST);
		close();
		context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
		hoverSlot(39);
		shot("preview-ender");
		check("an ender chest shows what was in it", () -> context.computeOnClient(client -> client.player.getInventory().getItem(3).getTooltipImage().isPresent()));
		close();
	}

	/** Servers show shops as chests. A click there may buy something. */
	private void fakeMenu() {
		context.waitTicks(100);
		onServer(() -> {
			SimpleContainer shop = new SimpleContainer(27);
			shop.setItem(3, new ItemStack(Items.STONE, 3));
			shop.setItem(1, new ItemStack(Items.STICK, 3));
			player().openMenu(new SimpleMenuProvider((id, inventory, player) -> ChestMenu.threeRows(id, inventory, shop), Component.literal("Shop")));
		});
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(5);
		shot("shop");
		clickSlot(4, InputConstants.MOUSE_BUTTON_MIDDLE);
		context.waitTicks(20);
		check("a shop is never sorted", () -> server.computeOnServer(s -> player().containerMenu.getSlot(3).getItem().getCount() == 3 && player().containerMenu.getSlot(1).getItem().getCount() == 3));
		close();
	}

	private void slowServer() {
		chest(true);
		give();
		fill(7);
		Map<String, Integer> before = totals(contents());
		openContainer(CHEST);
		hoverSlot(4);
		context.getInput().pressKey(InputConstants.KEY_R);
		eventually("sorting also works with 100 ms of lag", 100, () -> isSorted(contents()));
		check("nothing gets lost with lag", () -> totals(contents()).equals(before) && cursorEmpty() && carried(stack -> true) == 0);
		close();
	}
}
