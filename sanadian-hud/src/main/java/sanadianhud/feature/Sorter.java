package sanadianhud.feature;

import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Puts slots in order with left clicks. First it fills up stacks, then it moves every stack to its place.
 *
 * <p>Each click is worked out from what the slots hold at that moment, so it also ends well when the server changes something in between.
 */
final class Sorter {
	private final AbstractContainerMenu menu;
	private final List<Slot> slots;
	private final Comparator<ItemStack> order;
	/** Where the stack on the cursor came from. That slot is empty. */
	private int hole = -1;
	private int clicksLeft;

	Sorter(AbstractContainerMenu menu, List<Slot> slots, Comparator<ItemStack> order) {
		this.menu = menu;
		this.slots = slots;
		this.order = order;
		clicksLeft = slots.size() * 5 + 20;
	}

	/** Items in the order they are listed in the game, or by name, or the one you have most of first. */
	static Comparator<ItemStack> order(String by, List<Slot> slots) {
		Comparator<ItemStack> kind = Comparator.comparingInt(stack -> BuiltInRegistries.ITEM.getId(stack.getItem()));
		Comparator<ItemStack> name = Comparator.comparing(stack -> stack.getHoverName().getString());
		Comparator<ItemStack> amount = Comparator.comparingInt(stack -> -slots.stream().map(Slot::getItem).filter(other -> other.is(stack.getItem())).mapToInt(ItemStack::getCount).sum());
		Comparator<ItemStack> first = switch (by) {
			case "Name" -> name;
			case "Amount" -> amount.thenComparing(kind);
			default -> kind;
		};
		return first.thenComparing(kind).thenComparing(name).thenComparingInt(ItemStack::getDamageValue).thenComparingInt(ItemStack::hashItemAndComponents).thenComparing(Comparator.comparingInt(ItemStack::getCount).reversed());
	}

	/** The next slot to left click, or null when everything is in order. */
	Slot next() {
		if (clicksLeft-- <= 0) return null;
		int click = nextIndex();
		return click < 0 ? null : slots.get(click);
	}

	private int nextIndex() {
		ItemStack carried = menu.getCarried();
		if (carried.isEmpty()) {
			hole = IntStream.range(0, slots.size()).filter(i -> isPartial(at(i)) && partial(at(i), i, 0) >= 0).max().orElse(-1);
			if (hole < 0) hole = misplaced();
			return hole;
		}
		if (hole < 0) return -1;
		int same = isPartial(carried) ? partial(carried, hole, 0) : -1;
		return same >= 0 ? same : place(carried);
	}

	private ItemStack at(int index) {
		return slots.get(index).getItem();
	}

	private static boolean isPartial(ItemStack stack) {
		return !stack.isEmpty() && stack.getCount() < stack.getMaxStackSize();
	}

	/** Another stack of the same kind that is not full, or -1. */
	private int partial(ItemStack stack, int except, int from) {
		return IntStream.range(from, slots.size()).filter(i -> i != except && isPartial(at(i)) && ItemStack.isSameItemSameComponents(at(i), stack)).findFirst().orElse(-1);
	}

	/** What the slots should hold, with the carried stack counted as if it were still in its place. */
	private List<ItemStack> target(ItemStack carried) {
		return IntStream.range(0, slots.size()).mapToObj(i -> i == hole && !carried.isEmpty() ? carried : at(i)).filter(stack -> !stack.isEmpty()).sorted(order).toList();
	}

	private static boolean belongs(List<ItemStack> target, int index, ItemStack stack) {
		return index < target.size() ? ItemStack.matches(target.get(index), stack) : stack.isEmpty();
	}

	/** The stack that belongs in the first slot that is wrong, or -1 when none is. */
	private int misplaced() {
		List<ItemStack> target = target(ItemStack.EMPTY);
		for (int i = 0; i < target.size(); i++) {
			if (belongs(target, i, at(i))) continue;
			ItemStack wanted = target.get(i);
			return IntStream.range(i + 1, slots.size()).filter(from -> ItemStack.matches(at(from), wanted) && !belongs(target, from, at(from))).findFirst().orElse(-1);
		}
		return -1;
	}

	/** Where the carried stack belongs. Back to where it was if that place cannot be used yet. */
	private int place(ItemStack carried) {
		List<ItemStack> target = target(carried);
		for (int i = 0; i < target.size(); i++) {
			if (i == hole || !belongs(target, i, carried) || belongs(target, i, at(i))) continue;
			// A left click on the same kind fills it up instead of swapping. That is the same thing only with a full stack.
			if (at(i).isEmpty() || !isPartial(carried) || !ItemStack.isSameItemSameComponents(at(i), carried)) return i;
		}
		return hole;
	}
}
