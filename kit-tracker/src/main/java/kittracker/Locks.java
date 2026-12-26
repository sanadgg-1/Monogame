package kittracker;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Items in the bag that stay where they are: no mod counts or uses them, and no click or key moves them.
 *
 * <p>A lock belongs to an item in its slot. Once that is gone, other things that land there are free, and one of the same
 * kind that comes back is locked again.
 */
public final class Locks {
	private static final int SLOTS = Inventory.SLOT_OFFHAND + 1;
	private static final int COLOR = 0xFFFFC83C;
	private static final int PADLOCK = 0xFFFFFFFF;
	/** Sanadian HUD has a lock on the same click. Where it is installed that one is used. */
	private static final boolean HUD = FabricLoader.getInstance().isModLoaded("sanadianhud");

	private final Minecraft client = Minecraft.getInstance();
	private final Settings settings;
	private final Runnable changed;
	/** Which item is locked, by slot. */
	private final Map<Integer, String> locked = new TreeMap<>();
	private Path file;

	Locks(Settings settings, Path file, Runnable changed) {
		this.settings = settings;
		this.file = file;
		this.changed = changed;
		JsonObject json = SaveFiles.read(file);
		if (json == null) return;
		json.entrySet().forEach(entry -> {
			try {
				int slot = Integer.parseInt(entry.getKey());
				if (slot >= 0 && slot < SLOTS) locked.put(slot, entry.getValue().getAsString());
			} catch (RuntimeException e) {
				KitTracker.LOGGER.warn("Skipped a locked slot in {}", file, e);
			}
		});
	}

	/** Shows the locks and takes the clicks in every inventory. */
	static void register(Tracker tracker) {
		FabricLoader.getInstance().getObjectShare().put("kittracker:locked", (IntPredicate) index -> tracker.locks() != null && tracker.locks().isOwn(index));
		if (HUD) return;
		ScreenEvents.AFTER_INIT.register((client, opened, width, height) -> {
			if (!(opened instanceof AbstractContainerScreen<?> screen) || opened instanceof CreativeModeInventoryScreen) return;
			ScreenEvents.afterForeground(screen).register((drawn, graphics, mouseX, mouseY, delta) -> {
				if (tracker.locks() != null) tracker.locks().draw(screen, graphics);
			});
			ScreenMouseEvents.allowMouseClick(screen).register((clicked, event) -> tracker.locks() == null || !tracker.locks().click(screen, event));
		});
	}

	public static boolean isHud() {
		return HUD;
	}

	/** How many items are locked now. */
	public int count() {
		return (int) IntStream.range(0, SLOTS).filter(this::isLocked).count();
	}

	/** Whether there is a locked item in this slot of the bag, no matter which mod locked it. */
	public boolean isLocked(int index) {
		return isOwn(index) || HUD && FabricLoader.getInstance().getObjectShare().get("sanadianhud:locked") instanceof IntPredicate other && other.test(index) && !stack(index).isEmpty();
	}

	private boolean isOwn(int index) {
		if (!settings.locks || locked.isEmpty() || client.player == null) return false;
		String item = locked.get(index);
		return item != null && !stack(index).isEmpty() && item.equals(kind(stack(index)));
	}

	private ItemStack stack(int index) {
		return client.player.getInventory().getItem(index);
	}

	/** A bucket stays the same one, full or empty. */
	private static String kind(ItemStack stack) {
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		return id.endsWith("bucket") ? "bucket" : id;
	}

	/** Whether this very stack is in the bag and locked. */
	public boolean holds(ItemStack stack) {
		return !stack.isEmpty() && IntStream.range(0, SLOTS).anyMatch(index -> stack(index) == stack && isLocked(index));
	}

	/** Whether something like this is locked. */
	public boolean any(Predicate<ItemStack> item) {
		return IntStream.range(0, SLOTS).anyMatch(index -> isLocked(index) && item.test(stack(index)));
	}

	/** The server fills in the payment itself, and takes it from any slot. Null if nothing locked could be taken for this trade. */
	public String payment(MerchantOffer offer) {
		if (offer == null) return null;
		return IntStream.range(0, Inventory.INVENTORY_SIZE).filter(this::isLocked).mapToObj(this::stack)
				.filter(stack -> offer.getItemCostA().test(stack) || offer.getItemCostB().filter(cost -> cost.test(stack)).isPresent())
				.findFirst().map(stack -> stack.getHoverName().getString()).orElse(null);
	}

	private boolean click(AbstractContainerScreen<?> screen, MouseButtonEvent event) {
		if (!settings.locks || event.button() != InputConstants.MOUSE_BUTTON_LEFT || !event.hasAltDown() || !screen.getMenu().getCarried().isEmpty()) return false;
		Slot slot = screen.getHoveredSlot(event.x(), event.y());
		if (slot == null || slot.container != client.player.getInventory() || !slot.hasItem()) return false;
		int index = slot.getContainerSlot();
		boolean locking = !isOwn(index);
		if (locking) locked.put(index, kind(slot.getItem()));
		else locked.remove(index);
		client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), locking ? 1.4F : 0.9F, 0.25F));
		save();
		return true;
	}

	public void clear() {
		locked.clear();
		save();
	}

	private void save() {
		JsonObject json = new JsonObject();
		locked.forEach((slot, item) -> json.addProperty(String.valueOf(slot), item));
		SaveFiles.write(file, json);
		changed.run();
	}

	private void draw(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
		if (locked.isEmpty() || client.player == null) return;
		for (Slot slot : screen.getMenu().slots) {
			if (!slot.isActive() || slot.container != client.player.getInventory() || !isOwn(slot.getContainerSlot())) continue;
			int x = screen.leftPos + slot.x;
			int y = screen.topPos + slot.y;
			graphics.outline(x - 1, y - 1, 18, 18, COLOR);
			// A small padlock in the corner.
			graphics.outline(x + 1, y, 3, 3, PADLOCK);
			graphics.fill(x, y + 2, x + 5, y + 6, PADLOCK);
			graphics.fill(x + 2, y + 3, x + 3, y + 5, 0xFF303030);
		}
	}

	/** Whether a click would take a locked item away from its slot. */
	public boolean stops(int slotId, int button, ContainerInput input) {
		LocalPlayer player = client.player;
		if (player == null || input == ContainerInput.QUICK_CRAFT || input == ContainerInput.CLONE) return false;
		if (input == ContainerInput.SWAP && button >= 0 && button < SLOTS && isLocked(button)) return true;
		if (input == ContainerInput.PICKUP_ALL) {
			ItemStack held = player.containerMenu.getCarried();
			return player.containerMenu.slots.stream().anyMatch(other -> isLocked(player, other) && ItemStack.isSameItemSameComponents(other.getItem(), held));
		}
		return slotId >= 0 && slotId < player.containerMenu.slots.size() && isLocked(player, player.containerMenu.getSlot(slotId));
	}

	private boolean isLocked(LocalPlayer player, Slot slot) {
		return slot.container == player.getInventory() && isLocked(slot.getContainerSlot());
	}

	/** Drops the presses of keys that would throw a locked item away or put it in the other hand. */
	public void stopKeys() {
		LocalPlayer player = client.player;
		if (player == null || player.isSpectator()) return;
		int held = player.getInventory().getSelectedSlot();
		if (isLocked(held)) swallow(client.options.keyDrop);
		if (isLocked(held) || isLocked(Inventory.SLOT_OFFHAND)) swallow(client.options.keySwapOffhand);
	}

	private void swallow(KeyMapping key) {
		boolean pressed = false;
		while (key.consumeClick()) pressed = true;
		if (pressed) say("This item is locked");
	}

	/** Whether picking a block would put something else in the place of a locked item. */
	public boolean stopsPick() {
		LocalPlayer player = client.player;
		if (player == null || !isLocked(player.getInventory().getSuitableHotbarSlot())) return false;
		if (client.hitResult instanceof BlockHitResult block) {
			ItemStack wanted = new ItemStack(player.level().getBlockState(block.getBlockPos()).getBlock());
			// It only changes to that slot then.
			for (int i = 0; i < Inventory.SELECTION_SIZE; i++) if (!wanted.isEmpty() && stack(i).is(wanted.getItem())) return false;
		}
		say("The item in this slot is locked. Pick another slot first");
		return true;
	}

	public void say(String message) {
		client.player.sendOverlayMessage(Component.literal(message));
	}
}
