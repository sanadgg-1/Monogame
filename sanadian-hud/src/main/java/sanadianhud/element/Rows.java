package sanadianhud.element;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import sanadianhud.Smooth;

/** The rows of a panel. New ones fade in, old ones fade out, and the rest slides to its new place. */
final class Rows<T> {
	static final class Row<T> {
		private final Smooth place = new Smooth(16);
		private final Smooth seen = new Smooth(20);
		private T content;
		private int goal;
		private boolean here;

		T content() {
			return content;
		}

		/** How many rows are above it, with a part while it moves. */
		float place() {
			return place.value();
		}

		float seen() {
			return seen.value();
		}
	}

	private final Map<Object, Row<T>> rows = new LinkedHashMap<>();
	private final Function<T, Object> key;
	private final Smooth count = new Smooth(16);

	/** @param key what stays the same about a row while its content changes */
	Rows(Function<T, Object> key) {
		this.key = key;
	}

	void clear() {
		rows.clear();
	}

	/** Call once per frame or more often, with everything there is now from top to bottom. */
	void update(List<T> contents) {
		for (Row<T> row : rows.values()) row.here = false;
		int place = 0;
		for (T content : contents) {
			Row<T> row = rows.computeIfAbsent(key.apply(content), same -> new Row<>());
			if (row.content == null) {
				row.place.jump(place);
				// What was already there when the panel was last hidden needs no entrance.
				row.seen.enter(0, 1);
			}
			row.content = content;
			row.goal = place++;
			row.here = true;
		}
		for (Iterator<Row<T>> all = rows.values().iterator(); all.hasNext(); ) {
			Row<T> row = all.next();
			row.place.to(row.goal);
			if (row.seen.to(row.here ? 1 : 0) <= 0.01F && !row.here) all.remove();
		}
		count.to(place);
	}

	/** Those that are leaving first, so that the others are drawn on top. */
	List<Row<T>> all() {
		List<Row<T>> sorted = new ArrayList<>(rows.values());
		sorted.sort((one, other) -> Boolean.compare(one.here, other.here));
		return sorted;
	}

	boolean isEmpty() {
		return rows.isEmpty();
	}

	/** How many there are now, with a part while the panel grows or shrinks. */
	float count() {
		return count.value();
	}

	/** How much of the panel is left while its last row leaves. */
	float seen() {
		float seen = 0;
		for (Row<T> row : rows.values()) seen = Math.max(seen, row.seen());
		return seen;
	}
}
