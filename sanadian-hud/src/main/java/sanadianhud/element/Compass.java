package sanadianhud.element;

import net.minecraft.core.GlobalPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Style;

/** A strip along the top that turns with you. */
public final class Compass extends Element {
	private static final float WIDTH = 190;
	/** What the panels in the corners may need on a small screen. */
	private static final float CORNER = 88;
	private static final float DEGREES = 150;
	private static final String[] NAMES = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};

	private final Option.Toggle degrees = toggle("degrees", "Degrees", "The exact angle under the strip", false);
	private final Option.Toggle death = toggle("death", "Last death", "A red mark in the direction where you last died, with the distance", true);

	public Compass() {
		super("compass", "Compass", "A strip that shows which way you look and where you last died", Home.TOP, 1, false);
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		width = Math.min(WIDTH, canvas.graphics.guiWidth() - 2 * CORNER);
		height = degrees.on() ? 25 : 17;
		return true;
	}

	@Override
	protected void draw(Canvas canvas) {
		// Turned by whole pixels, so that all letters move together.
		float step = DEGREES / (width - 12) / canvas.pixels();
		float yaw = Mth.wrapDegrees(Math.round(client.gameRenderer.mainCamera().yRot() / step) * step);
		canvas.panel(0, 0, width, 17);
		for (int angle = 0; angle < 360; angle += 15) {
			float away = Mth.wrapDegrees(angle - yaw);
			if (Math.abs(away) > DEGREES / 2) continue;
			float x = width / 2 + away / DEGREES * (width - 12);
			float strength = 1 - Math.abs(away) / (DEGREES / 2);
			int alpha = Mth.clamp((int) (strength * 2.2F * 255), 0, 255) << 24;
			if (angle % 45 == 0) {
				boolean main = angle % 90 == 0;
				canvas.centered(main ? Canvas.Type.BOLD : Canvas.Type.SMALL, NAMES[angle / 45], x, 8.5F, alpha | (angle == 180 ? canvas.style.accentText(0.3F) : main ? Style.TEXT : Style.FAINT) & 0xFFFFFF);
			} else {
				canvas.fill(x - 0.35F, 7, 0.7F, 3, Colors.fade(alpha | 0xFFFFFF, 0.45F));
			}
		}
		canvas.bar(width / 2 - 4, 14.5F, 8, 1.5F, 0, 1, canvas.style.accent(0), canvas.style.accent(1));
		if (death.on()) client.player.getLastDeathLocation().ifPresent(where -> mark(canvas, where, yaw));
		if (degrees.on()) canvas.centered(Canvas.Type.SMALL, Math.floorMod(Math.round(yaw + 180), 360) + "°", width / 2, 21.5F, Style.TEXT);
	}

	private void mark(Canvas canvas, GlobalPos where, float yaw) {
		if (where.dimension() != client.level.dimension()) return;
		Vec3 way = Vec3.atCenterOf(where.pos()).subtract(client.player.position());
		int distance = (int) way.horizontalDistance();
		if (distance < 3) return;
		float away = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-way.x, way.z)) - yaw);
		float x = width / 2 + Math.clamp(away / DEGREES, -0.5F, 0.5F) * (width - 12);
		canvas.glow(x - 1.5F, 1.5F, 3, 3, 1.5F, 3, Colors.fade(Style.BAD, 0.7F));
		canvas.round(x - 1.5F, 1.5F, 3, 3, 1.5F, Style.BAD);
		canvas.centered(Canvas.Type.SMALL, distance + "m", Math.clamp(x, 12F, width - 12), 21, Style.BAD);
	}
}
