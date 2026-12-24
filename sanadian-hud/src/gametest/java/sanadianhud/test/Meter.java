package sanadianhud.test;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** How long the HUD takes per frame. */
public final class Meter {
	private static final Map<String, Long> NANOS = new HashMap<>();
	private static int depth;
	private static long started;

	private Meter() {}

	public static void begin() {
		if (depth++ == 0) started = System.nanoTime();
	}

	public static void end(String part) {
		if (--depth == 0) NANOS.merge(part, System.nanoTime() - started, Long::sum);
	}

	static String take(long frames) {
		double all = NANOS.values().stream().mapToLong(nanos -> nanos).sum() / 1e6 / frames;
		String parts = NANOS.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(9).map(part -> part.getKey() + " %.2f".formatted(part.getValue() / 1e6 / frames)).collect(Collectors.joining(", "));
		NANOS.clear();
		return "%.2f ms per frame in %d frames: ".formatted(all, frames) + parts;
	}
}
