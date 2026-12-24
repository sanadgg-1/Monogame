package sticktrader;

/** Spreads clicks out so a server's packet limit is never hit, while still allowing short bursts. */
final class PacketBudget {
	private double left;

	/** Call once per tick. */
	void refill(int packetsPerSecond) {
		left = Math.min(packetsPerSecond * 1.5, left + packetsPerSecond / 20.0);
	}

	/** One action may overdraw the budget. The next one then waits until it is paid back. */
	boolean ready() {
		return left > 0;
	}

	void spend() {
		left--;
	}
}
