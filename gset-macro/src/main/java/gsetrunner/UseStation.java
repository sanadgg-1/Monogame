package gsetrunner;

import grindworker.Approach;
import grindworker.Clicker;
import net.minecraft.core.BlockPos;

/** Walks up to a workstation and opens it. */
final class UseStation extends Opened {
	private final BlockPos pos;
	private final String what;
	private final String doing;
	private Approach approach;

	/**
	 * @param what such as "anvil"
	 * @param doing such as "combines Protection IV"
	 */
	UseStation(BlockPos pos, String what, String doing) {
		this.pos = pos;
		this.what = what;
		this.doing = doing;
	}

	@Override
	public String name() {
		return "Workshop";
	}

	@Override
	public String progress() {
		return doing;
	}

	@Override
	boolean isThere() {
		return approach != null && approach.isThere();
	}

	@Override
	boolean click() {
		if (approach == null) approach = approach(pos);
		return switch (approach.go()) {
			case COMING -> false;
			case THERE -> clicker.click(pos) == Clicker.State.CLICKED;
			case CUT_OFF, HIDDEN -> {
				fail("I can't get to the " + what + " at " + pos.toShortString());
				yield false;
			}
		};
	}

	@Override
	String closed() {
		return "the " + what + " at " + pos.toShortString() + " does not open";
	}

	@Override
	void finish() {
		done("used the " + what);
	}
}
