package sanadianhud.element;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.GameType;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria.RenderType;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.ServerWatch;
import sanadianhud.Smooth;
import sanadianhud.Style;

/** The player list, with the server's name and picture, player heads, ping and columns that fit the screen. */
public final class TabList extends Element {
	private static final float ROW = 12;
	private static final float GAP = 2;
	private static final float PADDING = 6;
	private static final float HEADER = 24;
	private static final float TOP = 8;
	private static final float ABOVE_HOTBAR = 56;
	private static final float MORE = 11;
	private static final int MAX_ROWS = 20;
	private static final float HEAD = 10;
	private static final int ICON_SIZE = 64;
	private static final Identifier ICON = Identifier.fromNamespaceAndPath("sanadianhud", "server_icon");

	private record Row(PlayerInfo player, Component name, Component score, float nameWidth, float scoreWidth) {}

	private final Option.Toggle heads = toggle("heads", "Player heads", "The face of every player in front of the name", true);
	private final Option.Toggle pings = toggle("pings", "Ping in numbers", "Milliseconds instead of bars", true);
	private final Option.Toggle serverText = toggle("text", "Text from the server", "What the server writes above and below its list", true);
	private final Option.Toggle status = toggle("status", "Server status", "Your ping, the server's speed and how long you have been on", true);
	private final Smooth open = new Smooth(18);
	/** Half the width and the bottom of the list while it is open. */
	private float halfWidth;
	private float bottom;
	private byte[] iconBytes;
	private boolean hasIcon;

	public TabList() {
		super("tab", "Tab list", "The player list, with heads, ping and the server's picture", Home.TOP, 1, true);
	}

	@Override
	public boolean movable() {
		return false;
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		return false;
	}

	@Override
	protected void draw(Canvas canvas) {}

	public boolean isOpen() {
		return client.options.keyPlayerList.isDown();
	}

	/** Whether the open list would lie on top of something else. */
	boolean covers(Element element) {
		float center = client.getWindow().getGuiScaledWidth() / 2F;
		return on && isOpen() && element.y() < bottom && element.x() < center + halfWidth && element.x() + element.drawnWidth() > center - halfWidth;
	}

	public void drawList(Canvas canvas) {
		PlayerTabOverlay vanilla = client.gui.hud.getTabList();
		vanilla.setVisible(isOpen());
		float shown = open.to(isOpen() ? 1 : 0);
		if (shown < 0.02F) return;

		Scoreboard scoreboard = client.level.getScoreboard();
		Objective objective = scoreboard.getDisplayObjective(DisplaySlot.LIST);
		List<Row> rows = new ArrayList<>();
		float nameWidth = 0;
		float scoreWidth = 0;
		for (PlayerInfo player : client.player.connection.getListedOnlinePlayers().stream().sorted(PlayerTabOverlay.PLAYER_COMPARATOR).toList()) {
			Component name = vanilla.getNameForDisplay(player);
			Component score = score(scoreboard, objective, player);
			Row row = new Row(player, name, score, canvas.width(Canvas.Type.MEDIUM, name), score == null ? 0 : canvas.width(Canvas.Type.MEDIUM, score) + 6);
			nameWidth = Math.max(nameWidth, row.nameWidth);
			scoreWidth = Math.max(scoreWidth, row.scoreWidth);
			rows.add(row);
		}
		int online = rows.size();
		float before = heads.on() ? HEAD + 5 : 3;
		float pingWidth = pings.on() ? canvas.width(Canvas.Type.SMALL, "999") + 5 : 13;
		float cell = Math.max(90, before + nameWidth + scoreWidth + 8 + pingWidth);

		float screenWidth = canvas.graphics.guiWidth();
		float screenHeight = canvas.graphics.guiHeight();
		int textWidth = (int) (screenWidth * 0.8F);
		List<FormattedCharSequence> above = serverText.on() && vanilla.header != null && !vanilla.header.getString().isBlank() ? client.font.split(vanilla.header, textWidth) : List.of();
		List<FormattedCharSequence> below = serverText.on() && vanilla.footer != null && !vanilla.footer.getString().isBlank() ? client.font.split(vanilla.footer, textWidth) : List.of();
		float textHeight = (above.isEmpty() ? 0 : above.size() * 9 + 5) + (below.isEmpty() ? 0 : below.size() * 9 + 5);

		// As large as possible, but smaller when there are too many players. The rest is only counted.
		int shrink = 0;
		float scale;
		int perColumn;
		int most;
		do {
			scale = Canvas.wholeScale(1, shrink);
			float room = (screenHeight - TOP - ABOVE_HOTBAR) / scale - HEADER - 2 * PADDING - textHeight - MORE;
			perColumn = Math.clamp((int) (room / (ROW + GAP)), 3, MAX_ROWS);
			most = Math.max(1, (int) (((screenWidth - 2 * TOP) / scale - 2 * PADDING + GAP) / (cell + GAP)));
		} while (perColumn * most < online && Canvas.wholeScale(1, ++shrink) < scale);
		int columns = Math.min(most, Math.max(1, Math.ceilDiv(online, perColumn)));
		int left = Math.max(0, online - columns * perColumn);
		rows = rows.subList(0, online - left);
		int lines = Math.ceilDiv(rows.size(), columns);

		String title = title();
		String players = online == 1 ? "1 player" : online + " players";
		float headerWidth = canvas.width(Canvas.Type.TITLE, title) + 100 + (icon() ? 24 : 0);
		float textNeeds = Math.max(above.stream().mapToInt(client.font::width).max().orElse(0), below.stream().mapToInt(client.font::width).max().orElse(0));
		float inner = Math.max(columns * (cell + GAP) - GAP, Math.max(Math.min(headerWidth, screenWidth * 0.8F), textNeeds));
		if (columns == 1) cell = inner;
		else cell = (inner + GAP) / columns - GAP;
		float panelWidth = inner + 2 * PADDING;
		float panelHeight = HEADER + PADDING + lines * (ROW + GAP) - GAP + textHeight + PADDING + (left > 0 ? MORE : 0);

		halfWidth = panelWidth * scale / 2;
		bottom = TOP + panelHeight * scale;
		canvas.alpha = shown;
		canvas.push((screenWidth - panelWidth * scale) / 2, TOP - (1 - shown) * 10, scale);
		canvas.glow(0, 0, panelWidth, panelHeight, canvas.style.corners.value(), 8, 0x60000000);
		canvas.panel(0, 0, panelWidth, panelHeight);
		header(canvas, title, players, panelWidth);

		float y = HEADER + PADDING;
		y = serverLines(canvas, above, panelWidth, y);
		for (int i = 0; i < rows.size(); i++) {
			row(canvas, rows.get(i), PADDING + i / lines * (cell + GAP), y + i % lines * (ROW + GAP), cell, before, pingWidth, objective);
		}
		y += lines * (ROW + GAP) - GAP;
		if (left > 0) {
			canvas.centered(Canvas.Type.SMALL, "and " + left + " more", panelWidth / 2, y + 7, Style.FAINT);
			y += MORE;
		}
		serverLines(canvas, below, panelWidth, y + 5);
		canvas.pop();
		canvas.alpha = 1;
	}

	private void header(Canvas canvas, String title, String players, float panelWidth) {
		float x = PADDING + 2;
		if (icon()) {
			canvas.picture(ICON, x - 2, 5, 18, ICON_SIZE);
			x += 22;
		}
		canvas.text(Canvas.Type.TITLE, canvas.fit(Canvas.Type.TITLE, title, panelWidth - x - 90), x, 14, Style.TEXT);
		float right = panelWidth - PADDING - 2;
		canvas.right(Canvas.Type.BOLD, players, right, status.on() ? 9.5F : 14, canvas.style.accentText(0.6F));
		if (status.on()) {
			float tps = ServerWatch.tps();
			int ping = ServerWatch.ping();
			String played = ServerWatch.played();
			canvas.right(Canvas.Type.SMALL, played, right, 18.5F, Style.FAINT);
			right -= canvas.width(Canvas.Type.SMALL, played) + 6;
			if (tps >= 0) {
				String text = String.format("%.1f TPS", tps);
				canvas.right(Canvas.Type.SMALL, text, right, 18.5F, ServerWatch.tpsColor(tps));
				right -= canvas.width(Canvas.Type.SMALL, text) + 6;
			}
			if (ping >= 0) canvas.right(Canvas.Type.SMALL, ping + " ms", right, 18.5F, ServerWatch.pingColor(ping));
		}
		canvas.fill(PADDING, HEADER, panelWidth - 2 * PADDING, 0.7F, 0x38FFFFFF);
	}

	private float serverLines(Canvas canvas, List<FormattedCharSequence> lines, float panelWidth, float y) {
		for (FormattedCharSequence line : lines) {
			canvas.push(panelWidth / 2 - client.font.width(line) / 2F, y, 1);
			canvas.graphics.text(client.font, line, 0, 0, Colors.fade(0xFFFFFFFF, canvas.alpha));
			canvas.pop();
			y += 9;
		}
		return lines.isEmpty() ? y : y + 5;
	}

	private void row(Canvas canvas, Row row, float x, float y, float cell, float before, float pingWidth, Objective objective) {
		boolean own = row.player.getProfile().id().equals(client.player.getUUID());
		boolean watching = row.player.getGameMode() == GameType.SPECTATOR;
		float radius = Math.min(4, canvas.style.corners.value());
		if (own) canvas.round(x, y, cell, ROW, radius, Colors.fade(canvas.style.accent(0.4F), 0.5F));
		else canvas.round(x, y, cell, ROW, radius, Colors.fade(Style.CARD, 0.6F));
		float middle = y + ROW / 2;
		if (heads.on()) canvas.face(row.player.getSkin(), row.player.showHat(), x + 2 + HEAD / 2, middle, HEAD);
		float nameRoom = cell - before - pingWidth - 4 - row.scoreWidth;
		float faded = canvas.alpha;
		if (watching) canvas.alpha *= 0.5F;
		if (row.nameWidth <= nameRoom) canvas.text(Canvas.Type.MEDIUM, row.name, x + before, middle, Style.TEXT);
		else canvas.text(Canvas.Type.MEDIUM, canvas.fit(Canvas.Type.MEDIUM, row.name.getString(), nameRoom), x + before, middle, Style.TEXT);
		canvas.alpha = faded;
		float right = x + cell - 4;
		int ping = row.player.getLatency();
		if (pings.on()) canvas.right(Canvas.Type.SMALL, ping < 0 ? "?" : String.valueOf(Math.min(ping, 9999)), right, middle, ServerWatch.pingColor(ping));
		else bars(canvas, right - 9, middle + 3.5F, ping);
		if (row.score != null && !watching) {
			boolean hearts = objective.getRenderType() == RenderType.HEARTS;
			float end = x + cell - pingWidth - 4;
			canvas.text(Canvas.Type.MEDIUM, row.score, end - canvas.width(Canvas.Type.MEDIUM, row.score), middle, hearts ? 0xFFFF7A85 : 0xFFFFD75E);
		}
	}

	private void bars(Canvas canvas, float x, float bottom, int ping) {
		int full = ping < 0 ? 0 : ping < 100 ? 4 : ping < 200 ? 3 : ping < 400 ? 2 : 1;
		for (int i = 0; i < 4; i++) {
			float high = 2 + i * 1.7F;
			canvas.fill(x + i * 2.4F, bottom - high, 1.7F, high, i < full ? ServerWatch.pingColor(ping) : 0x40FFFFFF);
		}
	}

	private static Component score(Scoreboard scoreboard, Objective objective, PlayerInfo player) {
		if (objective == null) return null;
		ReadOnlyScoreInfo score = scoreboard.getPlayerScoreInfo(ScoreHolder.fromGameProfile(player.getProfile()), objective);
		if (score == null) return null;
		if (objective.getRenderType() == RenderType.HEARTS) return Component.literal(score.value() + " ❤");
		return score.formatValue(objective.numberFormatOrDefault(StyledFormat.PLAYER_LIST_DEFAULT));
	}

	private String title() {
		ServerData server = client.getCurrentServer();
		if (server != null && !server.name.isBlank()) return server.name;
		return client.getSingleplayerServer() != null ? client.getSingleplayerServer().getWorldData().getLevelName() : "Players";
	}

	/** Loads the picture the server shows in the server list. */
	private boolean icon() {
		ServerData server = client.getCurrentServer();
		byte[] bytes = server == null ? null : server.getIconBytes();
		if (!Arrays.equals(bytes, iconBytes)) {
			iconBytes = bytes;
			hasIcon = false;
			if (bytes != null) {
				try {
					NativeImage image = NativeImage.read(bytes);
					hasIcon = image.getWidth() == ICON_SIZE && image.getHeight() == ICON_SIZE;
					if (hasIcon) client.getTextureManager().register(ICON, new DynamicTexture(ICON::toString, image));
					else image.close();
				} catch (IOException e) {
					// A broken picture is simply not shown.
				}
			}
		}
		return hasIcon;
	}
}
