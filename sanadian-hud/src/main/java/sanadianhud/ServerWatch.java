package sanadianhud;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.util.Util;

/** How well the server keeps up, measured from the time it sends every second. */
public final class ServerWatch {
	private record Sample(long gameTime, long millis) {}

	private static final int SAMPLES = 8;
	private static final Deque<Sample> RECENT = new ArrayDeque<>();
	private static long joined;

	private ServerWatch() {}

	public static void onTime(long gameTime) {
		long now = Util.getMillis();
		if (!RECENT.isEmpty() && gameTime <= RECENT.getLast().gameTime) RECENT.clear();
		RECENT.addLast(new Sample(gameTime, now));
		if (RECENT.size() > SAMPLES) RECENT.removeFirst();
	}

	static void onJoin() {
		RECENT.clear();
		joined = Util.getMillis();
	}

	/** Game ticks per second, or -1 while it is not known. */
	public static float tps() {
		if (RECENT.size() < 3) return -1;
		Sample first = RECENT.getFirst();
		Sample last = RECENT.getLast();
		return Math.min(20, (last.gameTime - first.gameTime) * 1000F / Math.max(1, last.millis - first.millis));
	}

	/** The player's own ping in milliseconds, or -1 on their own world. */
	public static int ping() {
		Minecraft client = Minecraft.getInstance();
		if (client.getSingleplayerServer() != null || client.getConnection() == null) return -1;
		PlayerInfo own = client.getConnection().getPlayerInfo(client.player.getUUID());
		return own == null ? -1 : own.getLatency();
	}

	/** Time since joining, such as 1:05:30. */
	public static String played() {
		long seconds = (Util.getMillis() - joined) / 1000;
		return seconds >= 3600 ? String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60) : String.format("%d:%02d", seconds / 60, seconds % 60);
	}

	public static int pingColor(int ping) {
		return ping < 0 ? Style.DIM : ping < 100 ? Style.GOOD : ping < 200 ? Style.MEDIUM : Style.BAD;
	}

	public static int tpsColor(float tps) {
		return tps < 0 ? Style.DIM : tps > 18 ? Style.GOOD : tps > 14 ? Style.MEDIUM : Style.BAD;
	}
}
