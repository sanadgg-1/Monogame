package kittracker.plan;

import java.util.HashMap;
import java.util.Map;

/** Everything in one or more places, counted. */
public record Stock(Map<String, Double> plain, Map<Gear, Integer> gear) {
	public Stock() {
		this(new HashMap<>(), new HashMap<>());
	}

	public void add(Thing thing, int count) {
		switch (thing) {
			case Thing.Plain(String key) -> plain.merge(key, (double) count, Double::sum);
			case Gear piece -> {
				gear.merge(piece, count, Integer::sum);
				// Anvil steps ask for books by name.
				if (piece.isBook()) plain.merge(Keys.book(piece.enchants()), (double) count, Double::sum);
			}
		}
	}

	public void addAll(Stock other) {
		other.plain.forEach((key, count) -> plain.merge(key, count, Double::sum));
		other.gear.forEach((piece, count) -> gear.merge(piece, count, Integer::sum));
	}
}
