package gsetrunner;

import grindworker.Chests;
import grindworker.Hands;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Puts things in the chests that are meant for them, and in empty or matching ones next to a single chest once that is full. */
final class Store extends ChestRound {
	private static final int AROUND = 5;
	private static final int HEIGHT = 3;

	private final List<BlockPos> own;
	private final String place;
	private final Predicate<ItemStack> item;
	private int before = -1;
	private int stored;
	/** So many of them stay in the bag. */
	private final int keep;
	/** Whether the open chest takes anything. Others that somebody sorted only get more of the same. */
	private boolean mine;

	/** @param place such as "your wood chest" */
	Store(BlockPos chest, String place, Predicate<ItemStack> item) {
		this(List.of(chest), place, item, 0);
	}

	/** @param keep so many stay in the bag, or a few more because it moves whole stacks */
	Store(BlockPos chest, String place, Predicate<ItemStack> item, int keep) {
		this(List.of(chest), place, item, keep);
	}

	/** @param own chests that take anything, the best one first */
	Store(List<BlockPos> own, String place, Predicate<ItemStack> item) {
		this(own, place, item, 0);
	}

	private Store(List<BlockPos> own, String place, Predicate<ItemStack> item, int keep) {
		super(own);
		this.own = List.copyOf(own);
		this.place = place;
		this.item = item;
		this.keep = keep;
	}

	/** The chests next to the main one, nearest first. Only known once the player is there. */
	private List<BlockPos> others() {
		BlockPos main = own.getFirst();
		Set<BlockPos> found = new HashSet<>();
		for (BlockPos pos : BlockPos.betweenClosed(main.offset(-AROUND, -HEIGHT, -AROUND), main.offset(AROUND, HEIGHT, AROUND))) {
			if (Chests.isChest(state(pos))) found.add(Chests.main(client.level, pos.immutable()));
		}
		found.remove(Chests.main(client.level, main));
		return found.stream().sorted(Comparator.comparingDouble(pos -> pos.distSqr(main))).toList();
	}

	@Override
	public String name() {
		return "Store";
	}

	@Override
	public String progress() {
		return "brings things to " + place;
	}

	private boolean isMovable(ItemStack stack) {
		return !stack.isEmpty() && item.test(stack);
	}

	private int carried() {
		int count = 0;
		for (int i = 0; i < 36; i++) if (!Hands.isLocked(i) && isMovable(player().getInventory().getItem(i))) count += player().getInventory().getItem(i).getCount();
		return count;
	}

	@Override
	boolean isEnough() {
		if (keep == 0) return carried() == 0;
		int carried = carried();
		for (int i = 0; i < 36; i++) {
			ItemStack stack = player().getInventory().getItem(i);
			if (!Hands.isLocked(i) && isMovable(stack) && carried - stack.getCount() >= keep) return false;
		}
		return true;
	}

	@Override
	boolean act() {
		List<Slot> inside = chests.contents();
		if (before < 0) {
			before = carried();
			mine = own.contains(chestsLeft.peek()) || inside.stream().noneMatch(Slot::hasItem);
			if (own.size() == 1 && mine && own.contains(chestsLeft.peek())) chestsLeft.addAll(others());
		}
		for (Slot slot : chests.carried()) {
			ItemStack stack = slot.getItem();
			if (!isMovable(stack) || Hands.isLocked(slot.getContainerSlot()) || !Chests.hasRoom(inside, stack)) continue;
			if (!mine && inside.stream().noneMatch(there -> there.getItem().is(stack.getItem()))) continue;
			if (keep > 0 && carried() - stack.getCount() < keep) continue;
			if (!clicks.ready()) return false;
			clicks.move(slot);
		}
		return true;
	}

	@Override
	void acted(BlockPos chest) {
		stored += before - carried();
		before = -1;
	}

	@Override
	void finish() {
		if (isEnough()) done(count(stored, "item", "items") + " stored");
		else if (stored > 0) done("only " + count(stored, "item", "items") + " fit in " + place);
		else fail(problem.isEmpty() ? place + " is full" : problem);
	}
}
