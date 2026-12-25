package gsetrunner;

import java.util.Map;
import kittracker.Tracker;
import kittracker.plan.Keys;
import kittracker.plan.KitPlan;
import kittracker.plan.Method.Kind;
import kittracker.plan.Planner.Step;

/**
 * What the rest of the kits costs with the prices of these villagers.
 *
 * @param needed emeralds that are still to be spent
 * @param have emeralds in the bag and the chests
 * @param packed how many of these are emerald blocks
 * @param price sticks for one emerald, on average over those who buy them, or 0 if nobody does
 * @param wood what the wood and sticks that are there bring, in emeralds
 * @param logs how many are still to be chopped
 */
record Sums(int needed, int have, int packed, double price, int wood, int logs) {
	private static final String STICK = "minecraft:stick";
	private static final int STICKS_PER_LOG = 8;
	private static final int STICKS_PER_PLANK = 2;
	static final double WOOD_MARGIN = 1.05;

	/** @param packed emeralds in blocks that may be used */
	static Sums of(KitPlan plan, Tracker tracker, int logs, int packed) {
		Map<String, Double> stock = tracker.stock().plain();
		double needed = plan.used(tracker.methods()).getOrDefault(Keys.EMERALD, 0.0);
		double sticks = 0;
		double emeralds = 0;
		for (Step step : plan.steps()) {
			if (step.method().kind() != Kind.SELL || !step.method().inputs().containsKey(STICK)) continue;
			sticks += step.times() * step.method().inputs().get(STICK);
			emeralds += step.times() * step.method().count();
		}
		double price = emeralds == 0 ? 0 : sticks / emeralds;
		double wood = stock.getOrDefault(STICK, 0.0) + STICKS_PER_LOG * sum(tracker, stock, "#minecraft:logs") + STICKS_PER_PLANK * sum(tracker, stock, "#minecraft:planks");
		return new Sums((int) Math.ceil(needed), (int) (double) stock.getOrDefault(Keys.EMERALD, 0.0) + packed, packed, price, price == 0 ? 0 : (int) (wood / price), logs);
	}

	/** Logs that no chest has. A few more than the plan says, because some stay up in the leaves. */
	static int logsMissing(KitPlan plan, Tracker tracker) {
		double logs = plan.steps().stream().filter(step -> step.method().kind() == Kind.GATHER && tracker.methods().members("#minecraft:logs").contains(step.output())).mapToDouble(Step::missing).sum();
		return (int) Math.ceil(logs * WOOD_MARGIN - 1e-6);
	}

	private static double sum(Tracker tracker, Map<String, Double> stock, String choice) {
		return tracker.methods().members(choice).stream().mapToDouble(item -> stock.getOrDefault(item, 0.0)).sum();
	}

	/** Emeralds that are neither there nor in the wood. */
	int missing() {
		return Math.max(0, needed - have - wood);
	}

	/** For the chat. @param panes whether the rest comes from glass panes */
	String describe(boolean panes) {
		if (needed <= have) return "The kit takes " + number(needed, "emerald") + " more, and you have " + have;
		String start = "The kit takes " + number(needed, "emerald") + ". You have " + have;
		if (panes) return start + ". The rest comes from glass panes";
		if (price == 0) return start;
		start += ", and your wood brings " + wood + " at " + Math.round(price) + " sticks each";
		return logs <= 0 ? start + ". That is enough, so no tree has to fall" : start + ". " + number(logs, "log") + " are missing, so I go chopping";
	}

	private static String number(int count, String what) {
		return String.format(java.util.Locale.ROOT, "%,d %s", count, what + (count == 1 ? "" : "s"));
	}
}
