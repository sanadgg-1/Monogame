package gsetrunner;

import grindworker.Job;
import grindworker.Miner;
import grindworker.Pickup;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Puts bookshelves down and breaks them for their books. */
final class Shelves extends Job {
	private static final int RANGE = 3;
	private static final int PICKUP_RANGE = 4;
	/** So long the server may take to say that it does not want the shelf there. */
	private static final int LOOK_TICKS = 6;
	private static final int MOST_REFUSALS = 4;

	private enum Phase { PLACE, LOOK, MINE, COLLECT }

	private final int count;
	private final Deque<BlockPos> places = new ArrayDeque<>();
	private Phase phase = Phase.PLACE;
	private Pickup pickup;
	private int broken;
	private int refused;
	private int ticks;

	Shelves(int count) {
		this.count = count;
	}

	@Override
	public String name() {
		return "Bookshelves";
	}

	@Override
	public String progress() {
		return "breaks bookshelves, " + broken + " of " + count;
	}

	@Override
	protected String begin() {
		pickup = new Pickup(walker, hands);
		findPlaces();
		return places.isEmpty() ? "there is no free spot for a bookshelf here" : null;
	}

	private void findPlaces() {
		places.clear();
		places.addAll(Room.around(feet(), RANGE));
	}

	@Override
	protected void tick() {
		switch (phase) {
			case PLACE -> {
				if (broken >= count) {
					done(count(broken, "bookshelf", "bookshelves") + " broken");
					return;
				}
				if (places.isEmpty()) {
					fail("I can't place a bookshelf here");
					return;
				}
				switch (placer.place(places.peek(), stack -> stack.is(Items.BOOKSHELF), state -> state.is(Blocks.BOOKSHELF))) {
					case PLACING -> {}
					case DONE -> {
						phase = Phase.LOOK;
						ticks = 0;
					}
					case NO_ITEM -> done(count(broken, "bookshelf", "bookshelves") + " broken");
					case CANT -> places.poll();
				}
			}
			case LOOK -> {
				if (!state(places.peek()).is(Blocks.BOOKSHELF)) {
					// Somebody protected this place.
					places.poll();
					if (++refused >= MOST_REFUSALS) fail("the server doesn't let me place bookshelves here");
					phase = Phase.PLACE;
				} else if (++ticks >= LOOK_TICKS) {
					phase = Phase.MINE;
				}
			}
			case MINE -> {
				switch (miner.mine(places.peek())) {
					case MINING -> {}
					case DONE -> {
						broken++;
						pickup.expect();
						phase = Phase.COLLECT;
					}
					case HIDDEN, NO_TOOL, REFUSED -> {
						BlockPos stays = places.poll();
						if (++refused >= MOST_REFUSALS) fail("I can't break the bookshelf at " + stays.toShortString());
						phase = Phase.PLACE;
					}
				}
			}
			case COLLECT -> {
				if (pickup.collect(places.peek(), PICKUP_RANGE, stack -> stack.is(Items.BOOK) || stack.is(Items.BOOKSHELF))) return;
				if (hands.freeSlots() == 0 && !hands.has(stack -> stack.is(Items.BOOK) && stack.getCount() + 3 <= stack.getMaxStackSize())) {
					done(count(broken, "bookshelf", "bookshelves") + " broken, the bag is full");
					return;
				}
				// The player may have walked away from the old places.
				findPlaces();
				phase = Phase.PLACE;
			}
		}
	}
}
