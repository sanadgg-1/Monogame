package kitautopilot;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;
import kittracker.Offer;
import kittracker.Things;
import kittracker.plan.Stock;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Finds items in the open container and in the player's half of it. */
final class Slots {
	private Slots() {}

	/** The 36 slots the player carries, without those that are not for the kits. */
	static List<Slot> carried(AbstractContainerMenu menu) {
		Inventory inventory = Minecraft.getInstance().player.getInventory();
		return menu.slots.stream().filter(slot -> slot.container == inventory && slot.getContainerSlot() < Inventory.INVENTORY_SIZE && !KitAutopilot.tracker().isKept(slot.getItem())).toList();
	}

	static List<Slot> container(AbstractContainerMenu menu) {
		Inventory inventory = Minecraft.getInstance().player.getInventory();
		return menu.slots.stream().filter(slot -> slot.container != inventory).toList();
	}

	/** The first slot with a matching item, or null. */
	static Slot find(List<Slot> slots, Predicate<ItemStack> item) {
		return with(slots, item).findFirst().orElse(null);
	}

	static Stream<Slot> with(List<Slot> slots, Predicate<ItemStack> item) {
		return slots.stream().filter(slot -> slot.hasItem() && item.test(slot.getItem()));
	}

	static int count(List<Slot> slots, Predicate<ItemStack> item) {
		return with(slots, item).mapToInt(slot -> slot.getItem().getCount()).sum();
	}

	static Slot empty(List<Slot> slots) {
		return slots.stream().filter(slot -> !slot.hasItem()).findFirst().orElse(null);
	}

	/** A slot this stack fits in, at least partly: with more of the same first, then an empty one. */
	static Slot roomFor(List<Slot> slots, ItemStack stack) {
		Slot same = find(slots, there -> ItemStack.isSameItemSameComponents(there, stack) && there.getCount() < there.getMaxStackSize());
		return same != null ? same : empty(slots);
	}

	static Stock stock(List<Slot> slots) {
		Stock stock = new Stock();
		Things.count(slots.stream().map(Slot::getItem), stock);
		return stock;
	}

	static Predicate<ItemStack> key(String key) {
		return stack -> Offer.key(stack).equals(key);
	}
}
