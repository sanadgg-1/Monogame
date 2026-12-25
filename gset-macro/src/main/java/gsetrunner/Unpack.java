package gsetrunner;

import grindworker.Hands;
import grindworker.Job;
import grindworker.Pulse;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Turns the emerald blocks in the bag into emeralds, right in the inventory. */
final class Unpack extends Job {
	private static final int ANSWER_TICKS = 60;

	private int before;
	private int waited;

	@Override
	public String name() {
		return "Unpack";
	}

	@Override
	public String progress() {
		return "unpacks emerald blocks";
	}

	@Override
	protected String begin() {
		before = hands.count(Take::isEmerald);
		return null;
	}

	@Override
	protected void tick() {
		if (!(player().containerMenu instanceof InventoryMenu menu)) {
			player().closeContainer();
			return;
		}
		if (!clicks.ready() || Pulse.isStalled()) return;
		Slot grid = menu.getInputGridSlots().getFirst();
		if (Take.isEmerald(menu.getResultSlot().getItem()) && hasRoom()) {
			clicks.move(menu.getResultSlot());
			waited = 0;
			return;
		}
		if (grid.hasItem()) {
			if (++waited < ANSWER_TICKS) return;
			clicks.move(grid);
			over();
			return;
		}
		Slot blocks = hasRoom() ? menu.slots.stream().filter(slot -> slot.container == player().getInventory() && slot.getContainerSlot() < 36 && !Hands.isLocked(slot.getContainerSlot()) && Take.isBlock(slot.getItem())).findFirst().orElse(null) : null;
		if (blocks == null) {
			over();
			return;
		}
		clicks.pick(blocks);
		clicks.pick(grid);
	}

	private boolean hasRoom() {
		return hands.freeSlots() > 0 || hands.has((ItemStack stack) -> Take.isEmerald(stack) && stack.getCount() <= stack.getMaxStackSize() - Pack.EACH);
	}

	private void over() {
		int more = hands.count(Take::isEmerald) - before;
		if (more > 0) done("unpacked " + more + " emeralds");
		else fail("the emerald blocks can't be unpacked");
	}
}
