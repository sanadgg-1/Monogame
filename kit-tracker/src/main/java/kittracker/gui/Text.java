package kittracker.gui;

import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** Turns numbers into text. */
public final class Text {
	private Text() {}

	public static String number(double value) {
		return String.format(Locale.ROOT, "%,d", (long) Math.ceil(value - 1e-6));
	}

	/** A number with its noun, such as "1 item" or "3 items". */
	public static String count(int count, String noun) {
		return number(count) + " " + noun + (count == 1 ? "" : "s");
	}

	/** A rough time, such as "3 h 20 min". */
	public static String time(double seconds) {
		long minutes = Math.round(seconds / 60);
		if (minutes < 1) return "under a minute";
		if (minutes < 60) return minutes + " min";
		long rest = minutes % 60;
		return minutes / 60 + " h" + (rest == 0 ? "" : " " + rest + " min");
	}

	/** How long one item takes, or nothing when unknown. */
	public static String each(double seconds) {
		if (seconds > 1e6) return "";
		if (seconds < 0.95) return "under 1 s each";
		return seconds < 90 ? String.format(Locale.ROOT, "%.0f s each", seconds) : time(seconds) + " each";
	}

	/** Ticks as minutes and seconds, such as "1:45". */
	public static String clock(int ticks) {
		int seconds = Math.ceilDiv(ticks, 20);
		return seconds / 60 + String.format(Locale.ROOT, ":%02d", seconds % 60);
	}

	public static String ago(long millis) {
		long minutes = Math.max(0, System.currentTimeMillis() - millis) / 60_000;
		if (minutes < 1) return "just now";
		if (minutes < 60) return minutes + " min ago";
		if (minutes < 60 * 24) return minutes / 60 + " h ago";
		long days = minutes / (60 * 24);
		return days == 1 ? "yesterday" : days + " days ago";
	}

	public static Component grey(String text) {
		return Component.literal(text).withStyle(ChatFormatting.GRAY);
	}

	public static Component colored(String text, ChatFormatting color) {
		return Component.literal(text).withStyle(color);
	}
}
