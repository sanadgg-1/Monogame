package gsetrunner;

import grindworker.Approach;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Turns all the glass in the bag into panes with a few clicks: the recipe book fills the grid with as much as fits, and
 * ctrl+Q crafts all of it at once and throws it on the ground. The player stands where the cartographer is in reach too, so
 * the panes lie right where they are sold. Where there is no such place the panes go into the bag instead.
 */
final class PaneMaker extends Crafting {
	static final int GLASS = 6;
	static final int PANES = 16;

	/** So long it looks for a place where both are in reach. */
	private static final int LOOK_TICKS = 160;
	private static final double CLOSE = 7;
	private static final int STEADY = 2;
	private static final int BAG = 36;
	private static final int STACK = 64;

	private final UUID cartographer;
	/** Whether the panes are thrown on the ground. */
	private boolean throwsThem;
	private int looking;
	private int glassBefore = -1;
	private int made;
	private BlockPos spot;
	private boolean full;

	/** @param cartographer who buys them, or null to put the panes in the bag */
	PaneMaker(BlockPos table, UUID cartographer) {
		super(table);
		this.cartographer = cartographer;
		throwsThem = cartographer != null;
	}

	@Override
	public String progress() {
		return made > 0 ? "makes glass panes, " + made + " so far" : "makes glass panes";
	}

	/** Where the panes lie, or null when they are in the bag. */
	BlockPos spot() {
		return spot;
	}

	static boolean isGlass(ItemStack stack) {
		return stack.is(Items.GLASS) && stack.getComponentsPatch().isEmpty();
	}

	@Override
	Item product() {
		return Items.GLASS_PANE;
	}

	@Override
	Approach place() {
		if (throwsThem && client.level.getEntity(cartographer) instanceof Villager villager) return approach(villager, table);
		throwsThem = false;
		return approach(table);
	}

	@Override
	void noPlace() {
		if (throwsThem) intoTheBag();
		else super.noPlace();
	}

	/** Nobody can click the table and the cartographer from the same place. */
	private void intoTheBag() {
		GsetRunner.LOGGER.info("No place to click both the table and the cartographer from, so the panes go into the bag");
		throwsThem = false;
		moveOn();
	}

	@Override
	boolean click() {
		if (throwsThem && !isThere() && table.closerToCenterThan(player().position(), CLOSE) && ++looking > LOOK_TICKS) intoTheBag();
		return super.click();
	}

	@Override
	Act act() {
		// Everything lands at the feet.
		if (throwsThem) body.look(player().position());
		return super.act();
	}

	@Override
	boolean fill(CraftingMenu menu) {
		int glass = hands.count(PaneMaker::isGlass);
		if (glassBefore < 0) glassBefore = glass;
		made = (glassBefore - glass) / GLASS * PANES;
		if (glass < GLASS) return false;
		full = !throwsThem && !hasRoom();
		if (full) return false;
		if (!fillByBook(menu)) fillByHand(menu);
		return true;
	}

	@Override
	boolean take(Slot result) {
		if (!throwsThem) return super.take(result);
		if (body.steadyFor() < STEADY) return false;
		spot = feet();
		clicks.throwAll(result);
		return true;
	}

	/** Puts the same number of glass in each of the first six slots. */
	private void fillByHand(CraftingMenu menu) {
		List<Slot> grid = menu.getInputGridSlots().subList(0, GLASS);
		List<Slot> stacks = new ArrayList<>();
		for (Slot slot : menu.slots) if (slot.container == player().getInventory() && slot.getContainerSlot() < BAG && isGlass(slot.getItem())) stacks.add(slot);
		List<Slot> whole = stacks.stream().filter(slot -> slot.getItem().getCount() == STACK).toList();
		if (whole.size() >= GLASS) {
			// Each goes to the next empty slot of the grid.
			whole.subList(0, GLASS).forEach(clicks::move);
			return;
		}
		// Small stacks go together first.
		while (stacks.size() > 1 && stacks.stream().noneMatch(slot -> slot.getItem().getCount() >= GLASS)) {
			clicks.pick(stacks.removeLast());
			clicks.pick(stacks.getFirst());
		}
		for (Slot slot : stacks) {
			int share = slot.getItem().getCount() / GLASS;
			if (share == 0 || grid.getFirst().getItem().getCount() + share > STACK) continue;
			clicks.pick(slot);
			clicks.drag(grid);
			if (!menu.getCarried().isEmpty()) clicks.pick(slot);
		}
	}

	private boolean hasRoom() {
		return hands.freeSlots() > 0 || hands.has(stack -> Pile.isPane(stack) && stack.getCount() <= STACK - PANES);
	}

	@Override
	void finish() {
		if (made > 0) done("made " + made + " glass panes" + (spot == null ? "" : " and dropped them at " + spot.toShortString()));
		else fail(full ? "the bag has no room for glass panes" : "the crafting table makes no glass panes");
	}
}
