package grindbrain.link;

import java.util.List;
import net.minecraft.core.BlockPos;

/** What Grind Brain needs from Kit Tracker. Answers are ready to read. */
public interface Kits {
	/**
	 * Something in storage or in the bag.
	 *
	 * @param what its name, or several if more than one fits
	 * @param spots where it is, the most first
	 */
	record Found(String what, int total, List<Spot> spots) {}

	/** @param pos null for the bag and the ender chest */
	record Spot(int count, String text, BlockPos pos) {}

	/** Whether there is anything to answer with: a world, and a kit with something in it. */
	String problem();

	/**
	 * What is still missing.
	 *
	 * @param kits for how many, or 0 for the goal
	 * @param more on top of the kits that are done
	 * @param most how many lines
	 */
	String missing(int kits, boolean more, int most);

	String ready();

	/** The steps that can be done now, or else the first ones. */
	String next(int most);

	String timeLeft();

	String setGoal(int kits);

	String waysToGet(String item);

	/** Who sells or buys it, and lights them up. */
	String traders(String item);

	/** Null if there is none of it. */
	Found find(String item);

	/** Lights up the chests with it. */
	void show(String item);

	/** Everything stored, the most first. */
	String storage(int most);
}
