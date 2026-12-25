package gsetrunner;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import kittracker.KitTracker;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** The box at the top right while the macro is active: the stage, what it is doing, and how many kits an hour gives. */
final class Panel {
	/** Where Sanadian HUD finds how much of the corner is taken. It puts its own panels below. */
	private static final String SHARED_HEIGHT = "gsetrunner:hud_height";
	private static final int WIDTH = 168;
	private static final int MARGIN = 4;
	private static final int PADDING = 6;
	private static final int LINE = 11;
	private static final int MOST_LINES = 2;
	/** The game shows a row of good effects in this corner, and one of bad ones below. */
	private static final int EFFECT_ROW = 26;

	static final int BACK = 0xD8121416;
	static final int EDGE = 0xFF2A2E31;
	static final int ACCENT = 0xFF2EE59D;
	static final int TEXT = 0xFFF4F4F4;
	static final int DIM = 0xFF9C9CA0;
	static final int WARN = 0xFFFACC15;

	/** One line. Without a value the text takes the whole width. */
	private record Line(String text, String value, int color) {}

	private final Minecraft client = Minecraft.getInstance();

	void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		List<Line> lines = lines();
		boolean shown = !lines.isEmpty() && client.player != null && !client.gui.hud.getDebugOverlay().showDebugScreen() && !(client.gui.screen() instanceof MacroScreen);
		if (!shown) {
			FabricLoader.getInstance().getObjectShare().put(SHARED_HEIGHT, 0);
			return;
		}
		Font font = client.font;
		int x = graphics.guiWidth() - WIDTH - MARGIN;
		int y = MARGIN + effects();
		Run run = GsetRunner.run();
		boolean hasBar = run != null && run.macro() != Config.Macro.EMERALDS;
		int height = 2 * PADDING + 14 + lines.size() * LINE + (hasBar ? 6 : 0);
		FabricLoader.getInstance().getObjectShare().put(SHARED_HEIGHT, y + height);
		graphics.fill(x, y, x + WIDTH, y + height, BACK);
		graphics.outline(x, y, WIDTH, height, EDGE);
		graphics.fill(x, y, x + WIDTH, y + 1, ACCENT);
		int left = x + PADDING;
		int right = x + WIDTH - PADDING;
		int top = y + PADDING;
		graphics.text(font, "GSET MACRO", left, top, ACCENT);
		if (run != null) right(graphics, font, clock(run.pace() == null ? 0 : run.pace().elapsed()), right, top, DIM);
		top += 14;
		for (Line line : lines) {
			graphics.text(font, line.text(), left, top, line.value().isEmpty() ? line.color() : DIM);
			right(graphics, font, line.value(), right, top, line.color());
			top += LINE;
		}
		if (!hasBar) return;
		int bar = WIDTH - 2 * PADDING;
		graphics.fill(left, top + 1, left + bar, top + 4, EDGE);
		graphics.fill(left, top + 1, left + (int) (bar * (run.pace() == null ? 0 : run.pace().progress())), top + 4, ACCENT);
	}

	private static void right(GuiGraphicsExtractor graphics, Font font, String text, int right, int y, int color) {
		graphics.text(font, text, right - font.width(text), y, color);
	}

	/** The height of the game's own icons, unless another mod has replaced them. */
	private int effects() {
		if (FabricLoader.getInstance().isModLoaded("sanadianhud")) return 0;
		var icons = client.player.getActiveEffects().stream().filter(effect -> effect.showIcon()).toList();
		if (icons.isEmpty()) return 0;
		return icons.stream().anyMatch(effect -> !effect.getEffect().value().isBeneficial()) ? 2 * EFFECT_ROW : EFFECT_ROW;
	}

	private List<Line> lines() {
		HandIndex index = GsetRunner.handIndex();
		List<Line> lines = new ArrayList<>();
		if (!GsetRunner.config().panel && index == null) return lines;
		if (index != null) {
			lines.add(new Line("Stage", "Index", TEXT));
			lines.add(new Line("Villagers", index.known() + " / " + index.all(), TEXT));
			wrap(lines, "Click every villager that glows once. Then it starts by itself", WARN);
			return lines;
		}
		Run run = GsetRunner.run();
		if (run == null) return lines;
		lines.add(new Line("Stage", run.stage(), TEXT));
		wrap(lines, run.doing(), TEXT);
		if (run.stage().equals("Index")) lines.add(new Line("Villagers", run.villagers().known() + " / " + run.villagers().all(), TEXT));
		if (run.usesPanes() && (run.panes().rounds() > 0 || run.macro() == Config.Macro.EMERALDS)) {
			lines.add(new Line("From glass panes", "+" + run.panes().shown(), ACCENT));
			if (run.macro() == Config.Macro.EMERALDS) lines.add(new Line("Emeralds per hour", emeraldsPerHour(run), ACCENT));
			lines.add(new Line("Round", String.valueOf(run.panes().rounds()), TEXT));
		}
		if (run.macro() == Config.Macro.EMERALDS) {
			lines.add(new Line("In the stash", String.valueOf(run.panes().stored()), TEXT));
			lines.add(new Line("In your bag", String.valueOf(run.emeraldsCarried()), TEXT));
			if (!run.needsYou().isEmpty()) wrap(lines, "Needs you: " + run.needsYou().getFirst(), WARN);
			return lines;
		}
		Sums sums = run.sums();
		if (sums != null && sums.needed() > 0) {
			lines.add(new Line("Emeralds", sums.have() + " / " + sums.needed(), sums.have() >= sums.needed() ? ACCENT : TEXT));
			lines.add(new Line("In your bag", String.valueOf(run.emeraldsCarried()), TEXT));
			if (sums.logs() > 0) lines.add(new Line("Logs to chop", String.valueOf(sums.logs()), TEXT));
		}
		var plan = KitTracker.tracker().plan();
		if (plan != null) lines.add(new Line("Gsets", plan.complete() + " / " + KitTracker.tracker().kit().wanted, TEXT));
		lines.add(new Line("Gsets per hour", perHour(run.pace()), ACCENT));
		lines.add(new Line("Time left", timeLeft(run.pace()), TEXT));
		if (!run.needsYou().isEmpty()) wrap(lines, "Needs you: " + run.needsYou().getFirst(), WARN);
		return lines;
	}

	private void wrap(List<Line> lines, String text, int color) {
		List<FormattedCharSequence> parts = client.font.split(Component.literal(capital(text)), WIDTH - 2 * PADDING);
		for (int i = 0; i < Math.min(MOST_LINES, parts.size()); i++) {
			StringBuilder line = new StringBuilder();
			parts.get(i).accept((index, style, codePoint) -> {
				line.appendCodePoint(codePoint);
				return true;
			});
			if (i == MOST_LINES - 1 && parts.size() > MOST_LINES) {
				while (client.font.width(line + "...") > WIDTH - 2 * PADDING) line.setLength(line.length() - 1);
				line.append("...");
			}
			lines.add(new Line(line.toString(), "", color));
		}
	}

	static String capital(String text) {
		return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
	}

	/** With walking and waiting. Too early in the first round to say anything. */
	static String emeraldsPerHour(Run run) {
		double seconds = run.pace() == null ? 0 : run.pace().elapsed();
		int made = run.panes().shown();
		return made <= 0 || seconds < 1 ? "..." : "~" + String.format(Locale.ROOT, "%,d", Math.round(made * 3600 / seconds));
	}

	static String perHour(Pace pace) {
		double kits = pace == null ? 0 : pace.kitsPerHour();
		return kits <= 0 ? "..." : kits < 0.1 ? "under 0.1" : "~" + String.format(Locale.ROOT, kits < 10 ? "%.1f" : "%.0f", kits);
	}

	static String timeLeft(Pace pace) {
		double seconds = pace == null ? -1 : pace.secondsLeft();
		if (seconds < 0) return "...";
		long minutes = Math.round(Math.ceil(seconds / 60));
		return minutes < 60 ? "~" + minutes + " min" : "~" + minutes / 60 + " h " + minutes % 60 + " min";
	}

	private static String clock(double seconds) {
		long whole = (long) seconds;
		return whole < 3600 ? String.format(Locale.ROOT, "%d:%02d", whole / 60, whole % 60) : String.format(Locale.ROOT, "%d:%02d:%02d", whole / 3600, whole / 60 % 60, whole % 60);
	}
}
