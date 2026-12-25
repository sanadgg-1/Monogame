package gsetrunner;

import grindworker.Clicker;
import grindworker.Goal;
import grindworker.Sight;
import grindworker.Walker;
import net.minecraft.core.BlockPos;

/** Walks up to a workstation and opens it. */
final class UseStation extends Opened {
	private final BlockPos pos;
	private final String what;
	private final String doing;
	private Goal goal;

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
		return Sight.see(player().getEyePosition(), pos) != null;
	}

	@Override
	boolean click() {
		if (isThere()) {
			walker.reset();
			return clicker.click(pos) == Clicker.State.CLICKED;
		}
		if (goal == null) goal = Goal.reach(pos);
		if (walker.go(goal) == Walker.State.STUCK) fail("I can't get to the " + what + " at " + pos.toShortString());
		return false;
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
