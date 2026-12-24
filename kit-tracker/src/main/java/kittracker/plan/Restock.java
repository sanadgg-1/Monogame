package kittracker.plan;

/**
 * Guesses when a villager's sold out trades come back. A villager restocks at its workstation during its working
 * hours: the first time that day right away, the second time at least two minutes later, and then the next day.
 *
 * @param soldOutAt game time when its trades were first seen sold out
 * @param day       which day that was
 * @param dayTick   time of that day, in ticks
 * @param times     how often it had restocked that day, as far as the player saw
 */
public record Restock(long soldOutAt, long day, int dayTick, int times) {
	public static final int DAY = 24_000;
	static final int WORK_STARTS = 2_000;
	static final int WORK_ENDS = 9_000;
	/** A villager gets to its workstation about every fifteen seconds. */
	static final int WALK = 400;
	static final int SECOND_REST = 2_400;
	static final int LONG_REST = 12_000;

	/** Moments of one world: its age, its day and the time of that day. */
	public record Time(long game, long day, int dayTick) {}

	/** Ticks until the trades are probably back, or 0. */
	public int ticksLeft(Time now) {
		// The player is on another server with the same name.
		if (now.game() < soldOutAt) return 0;
		long rest = times == 0 ? 0 : times == 1 ? SECOND_REST : LONG_REST;
		int restedAt = (int) ((dayTick + rest) % DAY);
		if (restedAt < WORK_STARTS || restedAt >= WORK_ENDS) rest += Math.floorMod(WORK_STARTS - restedAt, DAY);
		long left = soldOutAt + rest + WALK - now.game();
		// Sleeping makes the next working day come sooner.
		long untilNextWork = (day + 1 - now.day()) * DAY + WORK_STARTS + WALK - now.dayTick();
		return (int) Math.max(0, Math.min(left, untilNextWork));
	}

	/** How often a villager that has just been opened restocked today. */
	public int timesBy(Time now) {
		return now.day() != day || now.game() - soldOutAt > LONG_REST ? 0 : times;
	}
}
