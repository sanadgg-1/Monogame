package sanadianhud.element;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.BossEvent.BossBarColor;
import net.minecraft.world.BossEvent.BossBarOverlay;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Smooth;
import sanadianhud.Style;

public final class BossBars extends Element {
	private static final float WIDTH = 190;
	/** What the panels in the corners may need on a small screen. */
	private static final float CORNER = 88;
	private static final float ROW = 20;
	private static final int BAR = 5;
	private static final UUID EXAMPLE = new UUID(0, 0);

	private record Bar(UUID id, Component name, float progress, int color, int notches) {}

	private final Option.Toggle percent = toggle("percent", "Percent", "How much health the boss has left", true);
	private final Rows<Bar> rows = new Rows<>(Bar::id);
	private final Smooth wide = new Smooth(20);

	public BossBars() {
		super("boss", "Boss bars", "Health of bosses, raids and whatever else the server shows there", Home.TOP, 1, true);
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		List<Bar> bars = new ArrayList<>();
		for (LerpingBossEvent event : client.gui.hud.getBossOverlay().events.values()) {
			if ((bars.size() + 1) * ROW > canvas.graphics.guiHeight() / 3F) break;
			bars.add(new Bar(event.getId(), event.getName(), event.getProgress(), color(event.getColor()), notches(event.getOverlay())));
		}
		if (bars.isEmpty() && preview) bars.add(new Bar(EXAMPLE, Component.literal("Ender Dragon"), 0.7F, color(BossBarColor.PINK), 0));
		rows.update(bars);
		float widest = Math.min(WIDTH, canvas.graphics.guiWidth() - 2 * CORNER);
		for (Rows.Row<Bar> row : rows.all()) widest = Math.max(widest, canvas.width(Canvas.Type.BOLD, row.content().name) + 44);
		width = wide.to(widest);
		height = Math.max(1, rows.count()) * ROW + 2;
		return !rows.isEmpty();
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.alpha = rows.seen();
		canvas.panel(0, 0, width, height);
		for (Rows.Row<Bar> row : rows.all()) {
			Bar bar = row.content();
			canvas.alpha = row.seen();
			canvas.pushWhole(0, 1 + row.place() * ROW, 1);
			if (percent.on()) {
				canvas.text(Canvas.Type.BOLD, bar.name, 6, 6.5F, Style.TEXT);
				canvas.right(Canvas.Type.SMALL, Math.round(bar.progress * 100) + "%", width - 6, 6.5F, Colors.mix(bar.color, 0xFFFFFFFF, 0.4F));
			} else {
				canvas.centered(Canvas.Type.BOLD, bar.name, width / 2, 6.5F, Style.TEXT, false);
			}
			float inner = width - 12;
			canvas.bar(6, 12, inner, BAR, 0, 1, 0x60000000, 0x60000000);
			canvas.bar(6, 12, inner, BAR, 0, bar.progress, Colors.mix(bar.color, 0xFF000000, 0.25F), Colors.mix(bar.color, 0xFFFFFFFF, 0.2F));
			for (int i = 1; i < bar.notches; i++) canvas.fill(6 + inner * i / bar.notches, 12, 0.7F, BAR, 0x90000000);
			canvas.pop();
		}
		canvas.alpha = 1;
	}

	private static int notches(BossBarOverlay overlay) {
		return switch (overlay) {
			case PROGRESS -> 0;
			case NOTCHED_6 -> 6;
			case NOTCHED_10 -> 10;
			case NOTCHED_12 -> 12;
			case NOTCHED_20 -> 20;
		};
	}

	private static int color(BossBarColor color) {
		return switch (color) {
			case PINK -> 0xFFF062C0;
			case BLUE -> 0xFF4DA3FF;
			case RED -> 0xFFFF4D5E;
			case GREEN -> 0xFF4ADE80;
			case YELLOW -> 0xFFFFD23F;
			case PURPLE -> 0xFFA968FF;
			case WHITE -> 0xFFE8ECF4;
		};
	}
}
