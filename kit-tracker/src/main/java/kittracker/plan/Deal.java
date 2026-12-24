package kittracker.plan;

import java.util.Map;

/**
 * A trade that a villager really offers.
 *
 * @param inputs what it asks for each time
 * @param villager who it is, such as "librarian"
 * @param perRestock how often it does this before restocking
 */
public record Deal(String output, double count, Map<String, Double> inputs, String villager, int perRestock) {
	double emeralds() {
		return inputs.getOrDefault(Keys.EMERALD, 0.0);
	}
}
