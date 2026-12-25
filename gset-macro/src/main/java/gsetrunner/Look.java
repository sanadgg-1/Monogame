package gsetrunner;

import java.util.List;
import net.minecraft.core.BlockPos;

/** Opens a chest once, so that Kit Tracker knows what is in it. */
final class Look extends ChestRound {
	private final String place;
	private boolean seen;

	Look(BlockPos chest, String place) {
		super(List.of(chest));
		this.place = place;
	}

	@Override
	public String name() {
		return "Look";
	}

	@Override
	public String progress() {
		return "looks into " + place;
	}

	@Override
	boolean isEnough() {
		return seen;
	}

	@Override
	boolean act() {
		return true;
	}

	@Override
	void acted(BlockPos chest) {
		seen = true;
	}

	@Override
	void finish() {
		if (seen) done("looked into " + place);
		else fail(problem);
	}
}
