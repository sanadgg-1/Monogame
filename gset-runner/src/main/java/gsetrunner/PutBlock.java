package gsetrunner;

import grindworker.Goal;
import grindworker.Job;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Places a workstation, such as a new anvil where the last one broke. */
final class PutBlock extends Job {
	private static final double REACH = 3.5;
	private static final int LOOK_TICKS = 6;
	private static final int MOST_STANDS = 4;

	private final Deque<BlockPos> places;
	private final String what;
	private final Predicate<ItemStack> item;
	private final Predicate<BlockState> block;
	private final Set<BlockPos> stoodAt = new HashSet<>();
	private Goal goal;
	private int placedFor;

	/** @param places where it may go, best first */
	PutBlock(Collection<BlockPos> places, String what, Predicate<ItemStack> item, Predicate<BlockState> block) {
		this.places = new ArrayDeque<>(places);
		this.what = what;
		this.item = item;
		this.block = block;
	}

	@Override
	public String name() {
		return "Workshop";
	}

	@Override
	public String progress() {
		return "places a new " + what;
	}

	@Override
	protected void tick() {
		if (places.isEmpty()) {
			fail("there is no spot where I can place the " + what);
			return;
		}
		BlockPos pos = places.peek();
		if (placedFor > 0) {
			if (!block.test(state(pos))) next();
			else if (++placedFor > LOOK_TICKS) done("placed the " + what);
			return;
		}
		if (goal == null) goal = Goal.where(pos, REACH, feet -> !feet.equals(pos) && !feet.above().equals(pos) && !stoodAt.contains(feet));
		switch (walker.go(goal)) {
			case WALKING -> {
				return;
			}
			case STUCK -> {
				next();
				return;
			}
			case THERE -> {}
		}
		switch (placer.place(pos, item, block)) {
			case PLACING -> {}
			case DONE -> placedFor = 1;
			case NO_ITEM -> fail("the " + what + " is gone");
			case CANT -> {
				stoodAt.add(feet());
				goal = null;
				walker.reset();
				if (stoodAt.size() >= MOST_STANDS) next();
			}
		}
	}

	private void next() {
		places.poll();
		stoodAt.clear();
		goal = null;
		placedFor = 0;
		walker.reset();
	}
}
