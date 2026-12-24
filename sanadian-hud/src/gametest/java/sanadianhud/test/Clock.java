package sanadianhud.test;

/** Lets a test look at one frame after the other, however slow this computer is. */
public final class Clock {
	private static boolean stopped;
	private static long time;

	private Clock() {}

	public static long nanoTime() {
		return stopped ? time : System.nanoTime();
	}

	static void stop() {
		time = System.nanoTime();
		stopped = true;
	}

	static void advance(int millis) {
		time += millis * 1_000_000L;
	}

	static void run() {
		stopped = false;
	}
}
