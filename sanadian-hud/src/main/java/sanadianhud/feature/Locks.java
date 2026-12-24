package sanadianhud.feature;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.SanadianHud;

/** Slots that stay as they are, and a second thought before gear is dropped. */
public final class Locks extends Feature {
	private static final String LOCKED = "locked";
	private static final int SLOTS = Inventory.SLOT_OFFHAND + 1;
	private static final long SECOND_PRESS_MILLIS = 1500;

	private final Option.Toggle ask = toggle("ask", "Drop gear with two presses", "Tools, armor, enchanted items, totems and filled shulker boxes only drop when you press the key twice", true);
	private final Set<Integer> locked = new TreeSet<>();
	private ItemStack asked = ItemStack.EMPTY;
	private long askedAt;

	Locks() {
		super("locks", "Slot lock", "Hold Alt and click a slot of your inventory to lock it. What is in it can't be dropped, moved or sorted away", true);
	}

	@Override
	void register() {
		ScreenEvents.AFTER_INIT.register((client, opened, width, height) -> {
			if (!Containers.isUsual(opened)) return;
			AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) opened;
			ScreenEvents.afterForeground(screen).register((drawn, graphics, mouseX, mouseY, delta) -> run(() -> draw(screen, graphics)));
			ScreenMouseEvents.allowMouseClick(screen).register((clicked, event) -> !test(() -> click(screen, event)));
		});
	}

	public boolean isLocked(int index) {
		return on && locked.contains(index);
	}

	boolean isLocked(Slot slot) {
		return Containers.isOwn(slot) && isLocked(slot.getContainerSlot());
	}

	private boolean click(AbstractContainerScreen<?> screen, MouseButtonEvent event) {
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || !event.hasAltDown()) return false;
		Slot slot = screen.getHoveredSlot(event.x(), event.y());
		if (slot == null || !Containers.isOwn(slot)) return false;
		boolean locking = locked.add(slot.getContainerSlot()) || !locked.remove(slot.getContainerSlot());
		client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), locking ? 1.4F : 0.9F, 0.25F));
		SanadianHud.save();
		return true;
	}

	private void draw(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
		if (locked.isEmpty()) return;
		Canvas canvas = new Canvas(graphics);
		int color = canvas.style.accent(0.5F);
		for (Slot slot : screen.getMenu().slots) {
			if (!slot.isActive() || !isLocked(slot)) continue;
			float x = screen.leftPos + slot.x;
			float y = screen.topPos + slot.y;
			canvas.outline(x - 1, y - 1, 18, 18, 2, Math.max(1, Math.round(canvas.pixels() / 2)), Colors.fade(color, 0.8F));
			// A small padlock in the corner.
			canvas.outline(x + 0.7F, y - 0.4F, 3.4F, 4, 1.7F, Math.max(1, Math.round(canvas.pixels() / 2.5F)), 0xFFFFFFFF);
			canvas.round(x, y + 1.8F, 4.8F, 3.6F, 0.8F, 0xFFFFFFFF);
		}
	}

	/** Whether a click in a menu would take something out of a locked slot. */
	public boolean stops(Slot slot, int button, ContainerInput input) {
		return test(() -> {
			if (!Containers.isUsual(client.gui.screen())) return false;
			if (slot != null && isLocked(slot) && input != ContainerInput.QUICK_CRAFT) return true;
			if (input == ContainerInput.SWAP && isLocked(button)) return true;
			if (input == ContainerInput.PICKUP_ALL) {
				ItemStack carried = client.player.containerMenu.getCarried();
				return client.player.containerMenu.slots.stream().anyMatch(other -> isLocked(other) && ItemStack.isSameItemSameComponents(other.getItem(), carried));
			}
			return input == ContainerInput.THROW && slot != null && Containers.isOwn(slot) && asks(slot.getItem());
		});
	}

	/** Whether the drop key should do nothing this time. */
	public boolean stopsDrop() {
		return test(() -> {
			if (isLocked(client.player.getInventory().getSelectedSlot())) {
				client.player.sendOverlayMessage(Component.literal("This slot is locked"));
				return true;
			}
			return asks(client.player.getMainHandItem());
		});
	}

	private boolean asks(ItemStack stack) {
		if (!ask.on() || !isGear(stack) || client.player.hasInfiniteMaterials()) return false;
		long now = Util.getMillis();
		if (ItemStack.matches(asked, stack) && now - askedAt < SECOND_PRESS_MILLIS) {
			asked = ItemStack.EMPTY;
			return false;
		}
		asked = stack.copy();
		askedAt = now;
		client.player.sendOverlayMessage(Component.literal("Press again to drop ").append(stack.getHoverName()));
		return true;
	}

	private static boolean isGear(ItemStack stack) {
		return stack.isDamageableItem() || stack.isEnchanted() || stack.is(Items.TOTEM_OF_UNDYING) || stack.has(DataComponents.STORED_ENCHANTMENTS)
				|| stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems().iterator().hasNext();
	}

	@Override
	public void reset() {
		super.reset();
		locked.clear();
	}

	@Override
	protected void save(JsonObject saved) {
		super.save(saved);
		JsonArray slots = new JsonArray();
		locked.forEach(slots::add);
		saved.add(LOCKED, slots);
	}

	@Override
	protected void load(JsonObject saved) {
		super.load(saved);
		if (!(saved.get(LOCKED) instanceof JsonArray slots)) return;
		for (JsonElement slot : slots) if (slot.isJsonPrimitive() && slot.getAsInt() >= 0 && slot.getAsInt() < SLOTS) locked.add(slot.getAsInt());
	}
}
