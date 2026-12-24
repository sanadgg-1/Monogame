package sanadianhud.element;

import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.world.entity.LivingEntity;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Smooth;

/** Another crosshair. The colour changes when something can be hit. */
public final class Crosshair extends Element {
	private static final int SHADOW = 0x90000000;

	private final Option.Choice shape = choice("shape", "Shape", "What it looks like", "Cross", "Cross", "Cross and dot", "Dot", "Circle", "Circle and dot", "Corners");
	private final Option.Choice color = choice("color", "Colour", "The theme's colour, or a fixed one", "White", "White", "Theme", "Green", "Red", "Cyan", "Yellow", "Pink");
	private final Option.Slider size = slider("size", "Size", "How long the lines are", 1, 12, 4, "");
	private final Option.Slider gap = slider("gap", "Gap", "The space in the middle", 0, 10, 2, "");
	private final Option.Toggle target = toggle("target", "Red on targets", "Turns red while a mob or player is in reach", true);
	private final Smooth hot = new Smooth(20);

	public Crosshair() {
		super("crosshair", "Crosshair", "Another crosshair in place of the game's own", Home.CENTER, 1, false);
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

	/** False when the game would show no crosshair, or its own for debugging. */
	public boolean canDraw() {
		return client.options.getCameraType().isFirstPerson() && !client.player.isSpectator() && !client.gui.hud.getDebugOverlay().showDebugScreen();
	}

	public void drawCrosshair(Canvas canvas) {
		boolean aimed = target.on() && client.crosshairPickEntity instanceof LivingEntity living && living.isAlive();
		int tint = Colors.mix(color(canvas), 0xFFFF4040, hot.to(aimed ? 1 : 0));
		canvas.push(canvas.graphics.guiWidth() / 2F, canvas.graphics.guiHeight() / 2F, 1);
		draw(canvas, tint);
		if (client.options.attackIndicator().get() == AttackIndicatorStatus.CROSSHAIR) {
			float ready = client.player.getAttackStrengthScale(client.getDeltaTracker().getGameTimeDeltaPartialTick(false));
			if (ready < 1) {
				float y = Math.max(8, gap.value() + size.value() + 3);
				canvas.bar(-8, y, 16, 2, 0, 1, SHADOW, SHADOW);
				canvas.bar(-8, y, 16, 2, 0, ready, tint, tint);
			}
		}
		canvas.pop();
	}

	private int color(Canvas canvas) {
		return switch (color.chosen()) {
			case "Theme" -> canvas.style.accent(0.4F);
			case "Green" -> 0xFF4ADE80;
			case "Red" -> 0xFFFF4D5E;
			case "Cyan" -> 0xFF4DE8FF;
			case "Yellow" -> 0xFFFFD23F;
			case "Pink" -> 0xFFFF7FD0;
			default -> 0xFFFFFFFF;
		};
	}

	private void draw(Canvas canvas, int tint) {
		float inner = gap.value();
		float length = size.value();
		String chosen = shape.chosen();
		if (chosen.startsWith("Cross")) {
			for (int side = 0; side < 4; side++) {
				boolean across = side % 2 == 0;
				float from = side < 2 ? inner : -inner - length;
				line(canvas, across ? from : -0.5F, across ? -0.5F : from, across ? length : 1, across ? 1 : length, tint);
			}
		}
		if (chosen.startsWith("Circle")) {
			float radius = inner + length;
			canvas.outline(-radius - 0.35F, -radius - 0.35F, 2 * radius + 0.7F, 2 * radius + 0.7F, radius + 0.35F, 4, SHADOW);
			canvas.outline(-radius, -radius, 2 * radius, 2 * radius, radius, 2, tint);
		}
		if (chosen.equals("Corners")) {
			float far = inner + length;
			float arm = Math.max(1.5F, length / 2);
			for (int x = -1; x <= 1; x += 2) for (int y = -1; y <= 1; y += 2) {
				line(canvas, x < 0 ? -far : far - arm, y < 0 ? -far : far - 1, arm, 1, tint);
				line(canvas, x < 0 ? -far : far - 1, y < 0 ? -far : far - arm, 1, arm, tint);
			}
		}
		if (chosen.endsWith("ot")) {
			canvas.round(-1.7F, -1.7F, 3.4F, 3.4F, 1.7F, SHADOW);
			canvas.round(-1.2F, -1.2F, 2.4F, 2.4F, 1.2F, tint);
		}
	}

	private static void line(Canvas canvas, float x, float y, float width, float height, int tint) {
		canvas.fill(x - 0.35F, y - 0.35F, width + 0.7F, height + 0.7F, SHADOW);
		canvas.fill(x, y, width, height, tint);
	}
}
