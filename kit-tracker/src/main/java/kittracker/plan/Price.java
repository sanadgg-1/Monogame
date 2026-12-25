package kittracker.plan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * How the price of a trade moves. Whoever sells a lot of it before a restock pays more afterwards.
 *
 * @param base what it costs without anything else
 * @param demand goes up by every trade done before a restock, and down by every one that was left
 * @param multiplier how much the demand counts
 * @param special what a cured villager or a hero takes off, below zero
 * @param most never more than one stack
 */
public record Price(int base, int demand, float multiplier, int special, int most) {
	/** Far more restocks than anybody waits for. */
	private static final int MOST_RESTOCKS = 50;

	/** A trade that a villager offers. */
	public record Trade(Price price, int uses, int maxUses) {}

	/** One that stays the same. */
	public static Price fixed(int count) {
		return new Price(count, 0, 0, 0, count);
	}

	/** What it costs. The same sum as in the game. */
	public int now() {
		return Math.clamp((long) base + Math.max(0, (int) Math.floor((float) (base * demand) * multiplier)) + special, 1, Math.max(1, most));
	}

	/** @param uses how often it was done since the last restock */
	public Price afterRestock(int uses, int maxUses) {
		return new Price(base, demand + uses - (maxUses - uses), multiplier, special, most);
	}

	/** What this many trades cost together, always at the cheapest one that is not sold out, with a restock for everybody whenever nothing is left. */
	public static double total(List<Trade> trades, int times) {
		if (trades.isEmpty() || times <= 0) return 0;
		double total = 0;
		int left = times;
		List<Trade> open = new ArrayList<>(trades);
		for (int restocks = 0; restocks <= MOST_RESTOCKS; restocks++) {
			open.sort(Comparator.comparingInt(trade -> trade.price().now()));
			for (int i = 0; i < open.size(); i++) {
				Trade trade = open.get(i);
				int done = Math.clamp(trade.maxUses() - trade.uses(), 0, left);
				total += (double) done * trade.price().now();
				left -= done;
				open.set(i, new Trade(trade.price().afterRestock(trade.uses() + done, trade.maxUses()), 0, trade.maxUses()));
			}
			if (left == 0) return total;
		}
		return total + (double) left * open.stream().mapToInt(trade -> trade.price().now()).min().orElseThrow();
	}
}
