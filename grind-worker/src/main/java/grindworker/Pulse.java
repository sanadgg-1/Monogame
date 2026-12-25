package grindworker;

import java.util.Arrays;

/** Tells when the server hangs. It sends the time every 20 ticks, so it should be heard from that often. */
public final class Pulse {
	private static final long SECOND = 1_000_000_000L;
	/** Such a server just does not send the time regularly. */
	private static final long RARE = 5 * SECOND;
	private static final long MOST = 20 * SECOND;
	/** Shorter ones are not worth a line in the log. */
	private static final long LONG = 3 * SECOND;

	/** The last waits between two of them. One late one says nothing about the others, as a server often lags before it hangs. */
	private static final long[] WAITS = new long[10];
	private static int next;
	private static long last;

	static {
		Arrays.fill(WAITS, Long.MAX_VALUE);
	}

	private Pulse() {}

	public static void onTime() {
		long now = System.nanoTime();
		if (usual() < RARE && now - last > LONG && GrindWorker.worker().isBusy()) GrindWorker.LOGGER.info("The server hung for {} s", (now - last) / SECOND);
		WAITS[next] = last == 0 ? Long.MAX_VALUE : now - last;
		next = (next + 1) % WAITS.length;
		last = now;
	}

	/** Whether the server has stopped answering, although it did until just now. */
	public static boolean isStalled() {
		long usual = usual();
		long since = System.nanoTime() - last;
		return usual < RARE && since > usual * 3 / 2 && since < MOST;
	}

	private static long usual() {
		return Math.max(SECOND, Arrays.stream(WAITS).min().orElseThrow());
	}

	/** For the log. */
	static String describe() {
		return "last heard from the server " + (System.nanoTime() - last) / 1_000_000 + " ms ago, before that after " + WAITS[(next + WAITS.length - 1) % WAITS.length] / 1_000_000 + " ms";
	}
}
