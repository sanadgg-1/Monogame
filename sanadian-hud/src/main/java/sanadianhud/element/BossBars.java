package sanadianhud.element;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.BossEvent.BossBarColor;
import net.minecraft.world.BossEvent.BossBarOverlay;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Style;

public final class BossBars extends Element {
	private static final float WIDTH = 190;
	/** What the panels in the corners may need on a small screen. */
	private static final float CORNER = 88;
	private static final float ROW = 20;
	private static final int BAR = 5;

	private record Bar(Component name, float progress, int color, int notches) {}

	private final Option.Toggle percent = toggle("percent", "Percent", "How much health the boss has left", true);
	private final List<Bar> bars = new ArrayList<>();

	public BossBars() {
		super("boss", "Boss bars", "Health of bosses, raids and whatever else the server shows there", Home.TOP, 1, true);
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		bars.clear();
		for (LerpingBossEvent event : client.gui.hud.getBossOverlay().events.values()) {
			if ((bars.size() + 1) * ROW > canvas.graphics.guiHeight() / 3F) break;
			bars.add(new Bar(event.getName(), event.getProgress(), color(event.getColor()), notches(event.getOverlay())));
		}
		if (bars.isEmpty() && preview) bars.add(new Bar(Component.literal("Ender Dragon"), 0.7F, color(BossBarColor.PINK), 0));
		width = Math.min(WIDTH, canvas.graphics.guiWidth() - 2 * CORNER);
		for (Bar bar : bars) width = Math.max(width, canvas.width(Canvas.Type.BOLD, bar.name) + 44);
		height = bars.size() * ROW + 2;
		return !bars.isEmpty();
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.panel(0, 0, width, height);
		float y = 1;
		for (Bar bar : bars) {
			boolean number = percent.on();
			if (number) {
				canvas.text(Canvas.Type.BOLD, bar.name, 6, y + 6.5F, Style.TEXT);
				canvas.right(Canvas.Type.SMALL, Math.round(bar.progress * 100) + "%", width - 6, y + 6.5F, Colors.mix(bar.color, 0xFFFFFFFF, 0.4F));
			} else {
				canvas.centered(Canvas.Type.BOLD, bar.name, width / 2, y + 6.5F, Style.TEXT, false);
			}
			float inner = width - 12;
			canvas.bar(6, y + 12, inner, BAR, 0, 1, 0x60000000, 0x60000000);
			canvas.bar(6, y + 12, inner, BAR, 0, bar.progress, Colors.mix(bar.color, 0xFF000000, 0.25F), Colors.mix(bar.color, 0xFFFFFFFF, 0.2F));
			for (int i = 1; i < bar.notches; i++) canvas.fill(6 + inner * i / bar.notches, y + 12, 0.7F, BAR, 0x90000000);
			y += ROW;
		}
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
