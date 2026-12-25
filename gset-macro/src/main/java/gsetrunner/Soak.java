package gsetrunner;

import grindworker.Job;
import net.minecraft.world.entity.ExperienceOrb;

/** Stays until the XP of the trades is with the player, who only takes ten orbs a second. */
final class Soak extends Job {
	private static final double RANGE = 7;
	private static final int MOST_TICKS = 20 * 20;
	/** Orbs that can't get here. */
	private static final int STUCK_TICKS = 40;
	private static final int LATE_TICKS = 5;

	private int ticks;
	private int fewest = Integer.MAX_VALUE;
	private int same;
	private int levels = -1;

	@Override
	public String name() {
		return "XP";
	}

	@Override
	public String progress() {
		return "takes the XP of the trades";
	}

	@Override
	protected void tick() {
		if (levels < 0) levels = player().experienceLevel;
		int orbs = client.level.getEntitiesOfClass(ExperienceOrb.class, player().getBoundingBox().inflate(RANGE)).size();
		same = orbs < fewest ? 0 : same + 1;
		fewest = Math.min(fewest, orbs);
		if (++ticks < MOST_TICKS && (orbs > 0 ? same < STUCK_TICKS : same < LATE_TICKS)) return;
		done("level " + player().experienceLevel + ", it was " + levels);
	}
}
