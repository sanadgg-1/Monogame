package grindworker;

/** Tells when the server hangs. It sends the time once a second, so nothing that takes it a moment longer means anything then. */
public final class Pulse {
	private static final long LATE = 1_500_000_000L;
	/** Such a server just does not send the time. */
	private static final long MOST = 20_000_000_000L;

	private static long last;
	private static long interval = Long.MAX_VALUE;

	private Pulse() {}

	public static void onTime() {
		long now = System.nanoTime();
		interval = now - last;
		last = now;
	}

	/** Whether the server has stopped answering, although it did until just now. */
	public static boolean isStalled() {
		long since = System.nanoTime() - last;
		return interval <= LATE && since > LATE && since < MOST;
	}
}
