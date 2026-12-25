package gsetrunner;

import grindworker.Approach;
import grindworker.Clicker;
import java.util.List;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;

/** Fills the grid of a crafting table as far as it goes and takes everything at once, again and again. */
abstract class Crafting extends Opened {
	private static final int ANSWER_TICKS = 40;
	/** The server has long answered by then, so what is still in the grid stays there. */
	private static final int SOME_TICKS = 6;
	private static final int TRIES = 3;

	private enum Step { FILL, TAKE, WAIT }

	final BlockPos table;
	private Approach approach;
	private Step step = Step.FILL;
	private int waited;
	private int failures;
	private int left;
	/** Whether the server knows that the player can make it. Otherwise everything is put in by hand. */
	private boolean book = true;

	Crafting(BlockPos table) {
		this.table = table;
	}

	@Override
	public String name() {
		return "Craft";
	}

	abstract Item product();

	/** Puts something in the empty grid. @return false when nothing is left to do */
	abstract boolean fill(CraftingMenu menu);

	/** Takes all that the grid is enough for. @return false to try again in a moment */
	boolean take(Slot result) {
		clicks.move(result);
		return true;
	}

	/** The place to click the table from. */
	Approach place() {
		return approach(table);
	}

	/** There is no way to such a place. */
	void noPlace() {
		fail("I can't get to the crafting table at " + table.toShortString());
	}

	/** Looks for another place to stand. */
	final void moveOn() {
		approach = null;
		walker.reset();
	}

	@Override
	final boolean isThere() {
		return approach != null && approach.isThere();
	}

	@Override
	boolean click() {
		if (approach == null) approach = place();
		switch (approach.go()) {
			case COMING -> {}
			case THERE -> {
				return clicker.click(table) == Clicker.State.CLICKED;
			}
			case CUT_OFF, HIDDEN -> noPlace();
		}
		return false;
	}

	@Override
	final boolean actsItself() {
		return true;
	}

	@Override
	Act act() {
		if (!(player().containerMenu instanceof CraftingMenu menu)) return Act.DONE;
		if (!clicks.ready()) return Act.BUSY;
		Slot result = menu.getResultSlot();
		int inside = menu.getInputGridSlots().stream().mapToInt(slot -> slot.getItem().getCount()).sum();
		boolean isRight = result.getItem().is(product());
		switch (step) {
			case FILL -> {
				if (inside > 0) {
					// Something is left of the last try.
					empty(menu);
				} else {
					if (!fill(menu)) return Act.DONE;
					to(Step.TAKE);
				}
			}
			case TAKE -> {
				if (isRight) {
					if (!take(result)) return Act.BUSY;
					left = inside;
					to(Step.WAIT);
				} else if (++waited > ANSWER_TICKS + ping()) {
					// The server may not let the player use the book for it.
					book = false;
					if (++failures >= TRIES) return Act.DONE;
					to(Step.FILL);
				}
			}
			case WAIT -> {
				if (inside == 0 && !result.hasItem()) {
					failures = 0;
					to(Step.FILL);
				} else if (++waited > SOME_TICKS + ping() && isRight && inside < left) {
					// Some servers only make one at a time.
					to(Step.TAKE);
				} else if (waited > ANSWER_TICKS + ping()) {
					if (++failures < TRIES) {
						to(isRight ? Step.TAKE : Step.FILL);
					} else {
						empty(menu);
						return Act.DONE;
					}
				}
			}
		}
		return Act.BUSY;
	}

	private void to(Step next) {
		step = next;
		waited = 0;
	}

	private void empty(CraftingMenu menu) {
		for (Slot slot : menu.getInputGridSlots()) if (slot.hasItem()) clicks.move(slot);
	}

	/**
	 * Spreads each of these stacks evenly over slots of the grid that all hold the same number.
	 *
	 * @param most not more items than this altogether
	 * @return whether there is something in the grid now
	 */
	final boolean spread(List<Slot> stacks, List<Slot> grid, int most) {
		int each = 0;
		Slot rest = null;
		for (Slot stack : stacks) {
			int count = stack.getItem().getCount();
			int share = count / grid.size();
			if (share == 0 || count > most || each + share > stack.getItem().getMaxStackSize()) continue;
			clicks.pick(stack);
			clicks.drag(grid);
			each += share;
			most -= share * grid.size();
			// What is left of all of them goes together, so that it does not take a slot for each.
			if (rest == null) rest = stack;
			if (count % grid.size() > 0) clicks.pick(rest);
		}
		return each > 0;
	}

	/** Lets the recipe book fill the grid with as much as fits. @return false if the player has not learned the recipe */
	final boolean fillByBook(CraftingMenu menu) {
		RecipeDisplayId recipe = book ? recipe() : null;
		if (recipe == null) return false;
		client.gameMode.handlePlaceRecipe(menu.containerId, recipe, true);
		clicks.spend();
		return true;
	}

	/** What the game calls the recipe, or null. */
	private RecipeDisplayId recipe() {
		var context = SlotDisplayContext.fromLevel(client.level);
		for (RecipeCollection collection : player().getRecipeBook().getCollections()) {
			for (RecipeDisplayEntry entry : collection.getRecipes()) if (entry.resultItems(context).stream().anyMatch(stack -> stack.is(product()))) return entry.id();
		}
		return null;
	}

	@Override
	final String closed() {
		return "the crafting table at " + table.toShortString() + " does not open";
	}
}
