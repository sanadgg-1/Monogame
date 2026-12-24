package grindworker;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;

/** Opens the chests around and puts in what each of them already holds. The hotbar and locked slots stay. */
public final class PutAway extends Job {
	/** Far enough for a storage room, near enough not to wander off. */
	private static final int WALK_RANGE = 16;

	private final boolean walks;
	private final List<BlockPos> places = new ArrayList<>();
	private int all;
	private int stored;
	private int used;
	private int before;
	private boolean storing;
	private Goal goal;

	/** @param walks whether to visit chests further away too, not only those in reach */
	public PutAway(boolean walks) {
		this.walks = walks;
	}

	@Override
	public String name() {
		return "Put away";
	}

	@Override
	public String progress() {
		return count(stored, "item", "items") + " stored, " + (all - places.size()) + " of " + count(all, "chest", "chests");
	}

	@Override
	protected String begin() {
		if (movable(player().getInventory()).isEmpty()) return "there is nothing to put away. The hotbar and locked slots stay";
		int range = walks ? WALK_RANGE : (int) Math.ceil(player().blockInteractionRange()) + 1;
		Set<BlockPos> found = new HashSet<>();
		for (BlockPos pos : BlockPos.betweenClosed(feet().offset(-range, -Math.min(range, 6), -range), feet().offset(range, Math.min(range, 6), range))) {
			if (!Chests.isChest(state(pos)) || ChestBlock.isChestBlockedAt(client.level, pos) && state(pos).getBlock() instanceof ChestBlock) continue;
			BlockPos main = Chests.main(client.level, pos.immutable());
			if (walks || Sight.see(player().getEyePosition(), main) != null) found.add(main);
			// Only the other half may be in reach.
			else if (Sight.see(player().getEyePosition(), pos) != null) found.add(pos.immutable());
		}
		found.removeIf(pos -> !pos.equals(Chests.main(client.level, pos)) && found.contains(Chests.main(client.level, pos)));
		places.addAll(found);
		places.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player().position())));
		all = places.size();
		return all == 0 ? walks ? "there is no chest around" : "stand next to your chests first" : null;
	}

	private static List<ItemStack> movable(Inventory bag) {
		List<ItemStack> stacks = new ArrayList<>();
		for (int i = Inventory.SELECTION_SIZE; i < Inventory.INVENTORY_SIZE; i++) if (!bag.getItem(i).isEmpty() && !Hands.isLocked(i)) stacks.add(bag.getItem(i));
		return stacks;
	}

	private static boolean isMovable(Slot slot) {
		return slot.hasItem() && slot.getContainerSlot() >= Inventory.SELECTION_SIZE && !Hands.isLocked(slot.getContainerSlot());
	}

	private int carried() {
		return movable(player().getInventory()).stream().mapToInt(ItemStack::getCount).sum();
	}

	@Override
	protected void tick() {
		if (places.isEmpty() || movable(player().getInventory()).isEmpty() && !storing) {
			finish();
			return;
		}
		BlockPos chest = places.getFirst();
		if (walks && !chests.isBusy() && Sight.see(player().getEyePosition(), chest) == null) {
			if (goal == null) goal = Goal.where(chest, 5, feet -> Sight.see(Stance.on(feet, new Terrain(client.level).at(feet).floor()).eyes(), chest) != null);
			if (walker.go(goal) != Walker.State.WALKING) next();
			return;
		}
		switch (chests.open(chest)) {
			case FAILED -> next();
			case OPENING -> {}
			case OPEN -> store();
		}
	}

	private void store() {
		if (storing) {
			// The server has answered, so this is what really happened.
			int moved = before - carried();
			stored += moved;
			if (moved > 0) used++;
			storing = false;
			chests.close();
			next();
			return;
		}
		before = carried();
		List<Slot> inside = chests.contents();
		for (Slot slot : chests.carried()) {
			if (!isMovable(slot)) continue;
			ItemStack stack = slot.getItem();
			boolean belongs = inside.stream().anyMatch(there -> stack.getMaxStackSize() == 1 ? ItemStack.isSameItemSameComponents(there.getItem(), stack) || there.getItem().is(stack.getItem()) && !stack.isEnchanted() : there.getItem().is(stack.getItem()));
			if (!belongs || !Chests.hasRoom(inside, stack)) continue;
			if (!clicks.ready()) return;
			clicks.move(slot);
		}
		storing = true;
		clicks.sync();
	}

	private void next() {
		places.removeFirst();
		goal = null;
		walker.reset();
	}

	private void finish() {
		int left = movable(player().getInventory()).size();
		String rest = left == 0 ? "" : ". " + count(left, "stack has", "stacks have") + " no chest with the same item and room";
		done(stored == 0 ? "nothing here fits what you carry" + rest : count(stored, "item", "items") + " in " + count(used, "chest", "chests") + rest);
	}
}
