package gsetrunner;

import grindworker.Hands;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Makes emerald blocks, because a chest full of emeralds is soon full. Some emeralds stay as they are. */
final class Pack extends Crafting {
	/** Emeralds in a block. */
	static final int EACH = 9;
	private static final int STACK = 64;
	private static final int BAG = 36;

	private final int keep;
	private int before = -1;

	/** @param keep so many emeralds are not packed, or a few more */
	Pack(BlockPos table, int keep) {
		super(table);
		this.keep = keep;
	}

	@Override
	public String progress() {
		return "packs emeralds into blocks";
	}

	@Override
	Item product() {
		return Items.EMERALD_BLOCK;
	}

	private int blocks() {
		return hands.count(Take::isBlock);
	}

	@Override
	boolean fill(CraftingMenu menu) {
		if (before < 0) before = blocks();
		int spare = hands.count(Take::isEmerald) - keep;
		if (spare < EACH) return false;
		// The book takes all there is, up to a full grid.
		if (spare >= EACH * STACK && fillByBook(menu)) return true;
		List<Slot> stacks = new ArrayList<>();
		for (Slot slot : menu.slots) if (slot.container == player().getInventory() && slot.getContainerSlot() < BAG && !Hands.isLocked(slot.getContainerSlot()) && Take.isEmerald(slot.getItem())) stacks.add(slot);
		stacks.sort(Comparator.comparingInt((Slot slot) -> slot.getItem().getCount()).reversed());
		List<Slot> grid = menu.getInputGridSlots();
		boolean any = false;
		for (Slot slot : stacks) {
			int count = slot.getItem().getCount();
			int share = count / EACH;
			if (share == 0 || count > spare || grid.getFirst().getItem().getCount() + share > STACK) continue;
			clicks.pick(slot);
			clicks.drag(grid);
			if (!menu.getCarried().isEmpty()) clicks.pick(slot);
			spare -= share * EACH;
			any = true;
		}
		return any;
	}

	@Override
	void finish() {
		int made = before < 0 ? 0 : blocks() - before;
		if (made > 0) done("packed " + made * EACH + " emeralds into " + made + (made == 1 ? " block" : " blocks"));
		else fail("the crafting table makes no emerald blocks");
	}
}
