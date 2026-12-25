package gsetrunner;

import grindworker.Job;
import grindworker.Pickup;
import net.minecraft.core.BlockPos;

/** Picks up the glass panes that lie around, as far as the bag has room. */
final class Sweep extends Job {
	private static final int RANGE = 4;

	private final BlockPos spot;
	private Pickup pickup;
	private int before;

	Sweep(BlockPos spot) {
		this.spot = spot;
	}

	@Override
	public String name() {
		return "Pick up";
	}

	@Override
	public String progress() {
		return "picks up the glass panes";
	}

	@Override
	protected String begin() {
		pickup = new Pickup(walker, hands);
		before = hands.count(Pile::isPane);
		return null;
	}

	@Override
	protected void tick() {
		if (pickup.collect(spot, RANGE, Pile::isPane)) return;
		int more = hands.count(Pile::isPane) - before;
		if (more > 0) done("picked up " + more + " glass panes");
		else fail("no glass panes came into the bag");
	}
}
