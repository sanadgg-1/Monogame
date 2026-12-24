package sanadianhud.feature;

import java.util.List;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Util;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.block.EnderChestBlock;

/** Tells real storage from the menus that a server shows as if they were a chest, where a click could buy something. */
final class Containers {
	private static final long OPENING_MILLIS = 4000;

	private static long usedStorage = -OPENING_MILLIS;
	private static int checkedId = -1;
	private static AbstractContainerMenu checked;
	private static boolean storage;

	private Containers() {}

	static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide()) usedStorage = level.getBlockEntity(hit.getBlockPos()) instanceof Container || level.getBlockState(hit.getBlockPos()).getBlock() instanceof EnderChestBlock ? Util.getMillis() : -OPENING_MILLIS;
			return InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide()) usedStorage = entity instanceof Container ? Util.getMillis() : -OPENING_MILLIS;
			return InteractionResult.PASS;
		});
	}

	/** Whether the slots above the player's own hold things that are stored there. */
	static boolean isStorage(AbstractContainerScreen<?> screen) {
		AbstractContainerMenu menu = screen.getMenu();
		if (menu != checked || menu.containerId != checkedId) {
			checked = menu;
			checkedId = menu.containerId;
			boolean kind = menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu || menu instanceof HopperMenu || menu instanceof DispenserMenu;
			boolean named = screen.getTitle().getContents() instanceof TranslatableContents title && title.getKey().startsWith("container.");
			storage = kind && (named || Util.getMillis() - usedStorage < OPENING_MILLIS);
		}
		return storage;
	}

	/** Whether the player's own slots work as usual in it. */
	static boolean isUsual(Object screen) {
		return screen instanceof AbstractContainerScreen<?> && !(screen instanceof CreativeModeInventoryScreen) && !Minecraft.getInstance().player.isSpectator();
	}

	/** Whether letters go into a text field, such as the name in an anvil or the search of the recipe book. */
	static boolean isTyping(AbstractContainerScreen<?> screen) {
		GuiEventListener focused = screen.getFocused();
		EditBox field = focused instanceof EditBox box ? box : focused instanceof RecipeBookComponent<?> book && book.isVisible() ? book.searchBox : null;
		return field != null && field.canConsumeInput();
	}

	static boolean isOwn(Slot slot) {
		return slot.container instanceof Inventory;
	}

	static List<Slot> stored(AbstractContainerScreen<?> screen) {
		return isStorage(screen) ? screen.getMenu().slots.stream().filter(slot -> !isOwn(slot) && slot.isActive()).toList() : List.of();
	}

	/** The three rows of the player's inventory, or with the hotbar. */
	static List<Slot> own(AbstractContainerScreen<?> screen, boolean hotbar) {
		return screen.getMenu().slots.stream().filter(slot -> isOwn(slot) && slot.isActive() && slot.getContainerSlot() < Inventory.INVENTORY_SIZE && (hotbar || slot.getContainerSlot() >= Inventory.SELECTION_SIZE)).toList();
	}
}
