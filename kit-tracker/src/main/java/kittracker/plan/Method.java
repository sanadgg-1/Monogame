package kittracker.plan;

import java.util.Map;

/**
 * One way to get something.
 *
 * @param count how many come out each time
 * @param inputs what goes in each time
 * @param seconds rough hands-on time each time, only used to compare methods
 * @param how short description, such as "Buy from a master armorer"
 * @param perRestock how often one villager does this before restocking, or 0
 */
public record Method(Kind kind, String output, double count, Map<String, Double> inputs, double seconds, String how, int perRestock) {
	public enum Kind { GATHER, SELL, BUY, CRAFT, SMELT, BREW, SMITH, COMBINE }

	/** Stays the same between game starts, so a chosen method can be saved. */
	public String id() {
		return kind + "|" + how + "|" + String.join(",", inputs.keySet().stream().sorted().toList());
	}

	static Method gather(String output, double seconds, String how) {
		return new Method(Kind.GATHER, output, 1, Map.of(), seconds, how, 0);
	}
}
