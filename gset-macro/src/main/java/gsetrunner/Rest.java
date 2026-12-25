package gsetrunner;

import grindworker.Job;

/** Stands still until something is worth another look. */
final class Rest extends Job {
	private final String reason;
	private int left;
	/** How much longer it takes after the next look. */
	private final int more;

	/**
	 * @param ticks until the next look
	 * @param all how long it probably takes
	 * @param reason such as "the fletchers restock"
	 */
	Rest(int ticks, int all, String reason) {
		left = ticks;
		more = Math.max(0, all - ticks);
		this.reason = reason;
	}

	String reason() {
		return reason;
	}

	@Override
	public String name() {
		return "Wait";
	}

	@Override
	public String progress() {
		int seconds = Math.ceilDiv(left + more, 20);
		return "waits until " + reason + ", about " + (seconds >= 60 ? Math.ceilDiv(seconds, 60) + " min" : seconds + " s");
	}

	@Override
	protected void tick() {
		if (--left <= 0) done("waited until " + reason);
	}
}
