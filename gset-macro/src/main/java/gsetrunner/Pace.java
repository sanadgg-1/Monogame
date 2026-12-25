package gsetrunner;

import kittracker.Tracker;
import kittracker.plan.GearPlanner;
import kittracker.plan.Keys;
import kittracker.plan.KitPlan;
import kittracker.plan.Planner.Step;

/**
 * Tells how long the rest takes and how many kits an hour gives. The plan says how much work there is, and the time that
 * the work so far has taken says how fast it goes here, with the walking. Where the villagers don't restock fast enough,
 * they set the pace.
 */
final class Pace {
	/** Seconds that count as if everything had gone as planned, so that the first minute does not say too much. */
	private static final double TRUST = 150;
	private static final double FASTEST = 0.4;
	private static final double SLOWEST = 12;
	/** Seconds for an emerald made with glass panes. */
	static final double EMERALD = 0.5;
	private static final double LOG_BY_PLUGIN = 0.2;
	private static final double LOG_BY_HAND = 0.9;
	private static final double SHELF = 1.2;
	private static final double XP_PER_SECOND = 10;
	private static final double SALE = 0.4;
	private static final double PURCHASE = 0.6;
	private static final double VISIT = 6;
	private static final double STATION = 4;
	private static final double ANVIL_JOB = 10;
	private static final int REPLAN_UPDATES = 40;

	private final Tracker tracker;
	private long begun;
	private double left = -1;
	private double done;
	/** What one kit takes from nothing. */
	private double whole;
	/** Seconds until the villagers have traded all of the rest, and what they take for one kit. */
	private double tradesLeft;
	private double tradesWhole;
	/** When it began to wait, or 0, and for how long it did before. */
	private long restsSince;
	private double rested;
	private int villagers = -1;
	private int updates;

	Pace(Tracker tracker) {
		this.tracker = tracker;
	}

	/** Starts the clock, once the villagers are known. */
	void begin() {
		if (begun == 0) begun = System.nanoTime();
	}

	/** @param plugin whether the server fells the trees */
	void update(KitPlan plan, boolean plugin, Sellers sellers) {
		if (begun == 0) return;
		int known = sellers.count().known();
		double now = seconds(plan, plugin);
		// With other prices the plan is another one.
		if (known == villagers && left > now) done += left - now;
		left = now;
		tradesLeft = plan.steps().stream().mapToDouble(step -> sellers.secondsUntilTraded(step)).max().orElse(0);
		if (known != villagers || updates++ % REPLAN_UPDATES == 0) {
			KitPlan kit = tracker.planFromNothing();
			whole = seconds(kit, plugin);
			tradesWhole = kit.steps().stream().mapToDouble(step -> sellers.secondsToTrade(step)).max().orElse(0);
		}
		villagers = known;
	}

	/** Waiting for the villagers says nothing about how fast it works. */
	void rest(boolean rests) {
		if (rests == restsSince > 0) return;
		if (!rests) rested += (System.nanoTime() - restsSince) / 1e9;
		restsSince = rests ? System.nanoTime() : 0;
	}

	/** How much longer everything takes than the plan says. */
	private double slowness() {
		double waited = rested + (restsSince == 0 ? 0 : (System.nanoTime() - restsSince) / 1e9);
		return Math.clamp((Math.max(0, elapsed() - waited) + TRUST) / (done + TRUST), FASTEST, SLOWEST);
	}

	double elapsed() {
		return begun == 0 ? 0 : (System.nanoTime() - begun) / 1e9;
	}

	/** How many kits an hour gives, or 0 as long as nobody knows. */
	double kitsPerHour() {
		return whole <= 0 ? 0 : 3600 / Math.max(whole * slowness(), tradesWhole);
	}

	/** Until everything is done, or -1 as long as nobody knows. */
	double secondsLeft() {
		return left < 0 ? -1 : Math.max(left * slowness(), tradesLeft);
	}

	/** From 0 to 1. */
	double progress() {
		return left < 0 || done + left <= 0 ? 0 : done / (done + left);
	}

	/** The work that the macro does itself. What the player has to bring does not count. */
	private double seconds(KitPlan plan, boolean plugin) {
		double seconds = 0;
		for (Step step : plan.steps()) seconds += seconds(step, plugin);
		for (GearPlanner.Job job : plan.jobs()) if (job.books() != null) seconds += ANVIL_JOB * job.count();
		return seconds;
	}

	private double seconds(Step step, boolean plugin) {
		String output = step.output();
		return switch (step.method().kind()) {
			case GATHER -> {
				if (output.equals(Keys.XP)) yield step.missing() / XP_PER_SECOND;
				if (output.equals(Keys.EMERALD)) yield step.missing() * EMERALD;
				if (tracker.methods().members("#minecraft:logs").contains(output)) yield step.missing() * (plugin ? LOG_BY_PLUGIN : LOG_BY_HAND);
				yield step.method().inputs().containsKey("minecraft:bookshelf") ? step.times() * SHELF : 0;
			}
			case SELL -> VISIT + step.times() * SALE;
			case BUY -> VISIT + step.times() * PURCHASE;
			// Stick Trader makes these on the way.
			case CRAFT -> output.equals("minecraft:stick") || output.endsWith("_planks") ? 0 : STATION + step.seconds();
			default -> STATION + step.seconds();
		};
	}
}
