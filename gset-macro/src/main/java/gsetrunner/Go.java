package gsetrunner;

import grindworker.Goal;
import grindworker.Job;
import grindworker.Walker;
import net.minecraft.core.BlockPos;

/** Walks somewhere and waits a moment, so the server can show what is there. */
final class Go extends Job {
	private static final int LOOK_TICKS = 20;

	private final Goal goal;
	private final String where;
	private int there;

	/** @param where such as "your trees" */
	Go(BlockPos spot, double within, String where) {
		goal = Goal.near(spot, within);
		this.where = where;
	}

	@Override
	public String name() {
		return "Walk";
	}

	@Override
	public String progress() {
		return "walks to " + where;
	}

	@Override
	protected void tick() {
		switch (walker.go(goal)) {
			case WALKING -> {}
			case STUCK -> fail("I can't get to " + where);
			case THERE -> {
				if (++there >= LOOK_TICKS) done("at " + where);
			}
		}
	}
}
