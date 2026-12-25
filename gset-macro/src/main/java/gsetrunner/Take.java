package gsetrunner;

import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Takes emeralds along, up to a number of them. Any smaller number will do. */
final class Take extends ChestRound {
	private final int most;
	private int before = -1;

	Take(List<BlockPos> chests, int most) {
		super(chests);
		this.most = most;
	}

	static boolean isEmerald(ItemStack stack) {
		return stack.is(Items.EMERALD) && stack.getComponentsPatch().isEmpty();
	}

	/** Nine emeralds. */
	static boolean isBlock(ItemStack stack) {
		return stack.is(Items.EMERALD_BLOCK) && stack.getComponentsPatch().isEmpty();
	}

	@Override
	public String name() {
		return "Take";
	}

	@Override
	public String progress() {
		return "takes up to " + most + " emeralds along";
	}

	private int carried() {
		return hands.count(Take::isEmerald);
	}

	@Override
	boolean isEnough() {
		return before >= 0 && carried() >= most;
	}

	@Override
	boolean act() {
		if (before < 0) before = carried();
		// Large stacks first, as long as they are not too much.
		for (Slot slot : chests.contents().stream().filter(slot -> isEmerald(slot.getItem())).sorted(Comparator.comparingInt((Slot slot) -> slot.getItem().getCount()).reversed()).toList()) {
			int count = slot.getItem().getCount();
			if (carried() + count > most && carried() > 0) continue;
			if (hands.freeSlots() == 0 && !hands.has(stack -> isEmerald(stack) && stack.getCount() + count <= stack.getMaxStackSize())) return true;
			if (!clicks.ready()) return false;
			clicks.move(slot);
		}
		return true;
	}

	@Override
	void finish() {
		int carried = carried();
		if (carried > 0) done("has " + carried + " emeralds in the bag");
		else fail(problem.isEmpty() ? "your emerald stash is empty" : problem);
	}
}
