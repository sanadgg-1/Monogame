package sanadianhud.element;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import sanadianhud.Canvas;
import sanadianhud.Option;
import sanadianhud.Style;

/** The server's scoreboard on the right. */
public final class Sidebar extends Element {
	private static final float ROW = 10;
	private static final float TITLE = 15;
	private static final float PADDING = 6;
	private static final int MAX_LINES = 15;
	private static final Comparator<PlayerScoreEntry> ORDER = Comparator.comparing(PlayerScoreEntry::value).reversed().thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER);

	private record Line(Component name, Component score) {}

	private final Option.Choice scores = choice("scores", "Numbers", "Servers often use the numbers only to sort the lines. Automatic hides those", "Automatic", "Automatic", "Show", "Hide");
	private final List<Line> lines = new ArrayList<>();
	private Component title;

	public Sidebar() {
		super("sidebar", "Scoreboard", "The server's scoreboard", Home.RIGHT, 0.75F, true);
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		lines.clear();
		title = null;
		Scoreboard scoreboard = client.level.getScoreboard();
		Objective objective = null;
		PlayerTeam own = scoreboard.getPlayersTeam(client.player.getScoreboardName());
		if (own != null && own.getColor().isPresent()) objective = scoreboard.getDisplayObjective(own.getColor().get().displaySlot());
		if (objective == null) objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (objective != null) {
			title = objective.getDisplayName();
			List<PlayerScoreEntry> entries = scoreboard.listPlayerScores(objective).stream().filter(entry -> !entry.isHidden()).sorted(ORDER).limit(MAX_LINES).toList();
			boolean numbers = scores.is("Show") || scores.is("Automatic") && !onlySorted(entries);
			for (PlayerScoreEntry entry : entries) {
				Component score = numbers ? entry.formatValue(objective.numberFormatOrDefault(StyledFormat.SIDEBAR_DEFAULT)) : Component.empty();
				lines.add(new Line(PlayerTeam.formatNameForTeam(scoreboard.getPlayersTeam(entry.owner()), entry.ownerName()), score));
			}
		} else if (preview) {
			title = Component.literal("Scoreboard");
			lines.add(new Line(Component.literal("Kills"), Component.literal("12")));
			lines.add(new Line(Component.literal("Deaths"), Component.literal("3")));
		}
		if (title == null) return false;
		width = canvas.width(Canvas.Type.BOLD, title);
		for (Line line : lines) {
			float score = canvas.width(Canvas.Type.MEDIUM, line.score);
			width = Math.max(width, canvas.width(Canvas.Type.MEDIUM, line.name) + (score > 0 ? score + 8 : 0));
		}
		width += 2 * PADDING;
		height = TITLE + lines.size() * ROW + (lines.isEmpty() ? 0 : PADDING - 1);
		return true;
	}

	/** Numbers that count down by one per line are only there to sort the lines. */
	private static boolean onlySorted(List<PlayerScoreEntry> entries) {
		if (entries.size() < 3) return false;
		for (int i = 1; i < entries.size(); i++) if (entries.get(i - 1).value() - entries.get(i).value() != 1) return false;
		return true;
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.panel(0, 0, width, height);
		canvas.centered(Canvas.Type.BOLD, title, width / 2, TITLE / 2, Style.TEXT, false);
		float y = TITLE;
		for (Line line : lines) {
			canvas.text(Canvas.Type.MEDIUM, line.name, PADDING, y + ROW / 2, Style.TEXT);
			canvas.text(Canvas.Type.MEDIUM, line.score, width - PADDING - canvas.width(Canvas.Type.MEDIUM, line.score), y + ROW / 2, canvas.style.accentText(0.5F));
			y += ROW;
		}
	}
}
