package grindbrain.words;

import java.util.List;

/** What the player asked for, in a form the mod can act on. */
public sealed interface Order {
	/** Jobs for Grind Worker, one after the other. */
	record Work(List<Task> tasks) implements Order {}

	record Stop() implements Order {}

	/** What Grind Worker is doing. */
	record Status() implements Order {}

	/**
	 * What is still missing.
	 *
	 * @param kits for how many, or 0 for the goal
	 * @param more on top of the kits that are done
	 */
	record Missing(int kits, boolean more) implements Order {}

	/** How many kits are done. */
	record Ready() implements Order {}

	record Next() implements Order {}

	/** How long the rest of the plan takes. */
	record TimeLeft() implements Order {}

	record Goal(int kits) implements Order {}

	/** Ways to get an item, quickest first. */
	record HowToGet(String item) implements Order {}

	/** Who sells or buys it. */
	record Traders(String item) implements Order {}

	/** A saved place or an item in storage. */
	record Where(String name) implements Order {}

	record HowMany(String item) implements Order {}

	/** Lights up the chests with it. */
	record Show(String item) implements Order {}

	record Places() implements Order {}

	record SavePlace(String name) implements Order {}

	record Help() implements Order {}

	/** Not understood without Claude. */
	record Unknown(String text) implements Order {}

	/** One job. A number of 0 stands for what is set in Grind Worker. */
	sealed interface Task {
		record Tunnel(int blocks) implements Task {}

		record Trees(int trees) implements Task {}

		record Farm(boolean keepsGoing) implements Task {}

		record Fish(int bites) implements Task {}

		record Mend() implements Task {}

		record Build() implements Task {}

		record PutAway() implements Task {}

		/** A saved place, or else the chest with the most of an item. */
		record GoTo(String place) implements Task {}

		/** @param y null for the surface */
		record GoToSpot(int x, Integer y, int z) implements Task {}

		/** To where the player stood when they gave the order. */
		record Back() implements Task {}
	}
}
