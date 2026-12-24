package sanadianhud.element;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.KeyMapping;
import net.minecraft.util.Util;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Smooth;
import sanadianhud.Style;

/** The keys and mouse buttons you press, for videos and streams. */
public final class Keys extends Element {
	private static final float KEY = 18;
	private static final float GAP = 2;
	private static final Deque<Long> LEFT_CLICKS = new ArrayDeque<>();
	private static final Deque<Long> RIGHT_CLICKS = new ArrayDeque<>();

	private final Option.Toggle clicks = toggle("clicks", "Clicks per second", "A number on each mouse button", true);
	private final Smooth[] pressed = new Smooth[7];

	public Keys() {
		super("keys", "Keystrokes", "The keys and mouse buttons you press, for videos and streams", Home.TOP_LEFT, 1, false);
		for (int i = 0; i < pressed.length; i++) pressed[i] = new Smooth(24);
	}

	public static void onClick(boolean left) {
		(left ? LEFT_CLICKS : RIGHT_CLICKS).addLast(Util.getMillis());
	}

	private static int perSecond(Deque<Long> clicks) {
		while (!clicks.isEmpty() && Util.getMillis() - clicks.getFirst() > 1000) clicks.removeFirst();
		return clicks.size();
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		width = 3 * KEY + 2 * GAP;
		height = 3 * KEY + 10 + 3 * GAP;
		return true;
	}

	@Override
	protected void draw(Canvas canvas) {
		float step = KEY + GAP;
		key(canvas, 0, client.options.keyUp, step, 0, KEY, KEY);
		key(canvas, 1, client.options.keyLeft, 0, step, KEY, KEY);
		key(canvas, 2, client.options.keyDown, step, step, KEY, KEY);
		key(canvas, 3, client.options.keyRight, 2 * step, step, KEY, KEY);
		float half = (width - GAP) / 2;
		mouse(canvas, 4, client.options.keyAttack, "LMB", perSecond(LEFT_CLICKS), 0, 2 * step, half);
		mouse(canvas, 5, client.options.keyUse, "RMB", perSecond(RIGHT_CLICKS), half + GAP, 2 * step, half);
		float light = press(canvas, 6, client.options.keyJump, 0, 3 * step, width, 10);
		canvas.bar(width / 2 - 12, 3 * step + 4.25F, 24, 1.5F, 0, 1, Colors.mix(Style.FAINT, Style.TEXT, light), Colors.mix(Style.FAINT, Style.TEXT, light));
	}

	private float press(Canvas canvas, int index, KeyMapping key, float x, float y, float keyWidth, float keyHeight) {
		float light = pressed[index].to(key.isDown() ? 1 : 0);
		canvas.panel(x, y, keyWidth, keyHeight);
		canvas.round(x, y, keyWidth, keyHeight, canvas.style.corners.value(), Colors.fade(canvas.style.accent(0), 0.75F * light), Colors.fade(canvas.style.accent(1), 0.75F * light));
		return light;
	}

	private void key(Canvas canvas, int index, KeyMapping key, float x, float y, float keyWidth, float keyHeight) {
		float light = press(canvas, index, key, x, y, keyWidth, keyHeight);
		canvas.centered(Canvas.Type.BOLD, canvas.fit(Canvas.Type.BOLD, key.getTranslatedKeyMessage().getString().toUpperCase(), keyWidth - 2), x + keyWidth / 2, y + keyHeight / 2, Colors.mix(Style.FAINT, Style.TEXT, light));
	}

	private void mouse(Canvas canvas, int index, KeyMapping key, String name, int count, float x, float y, float keyWidth) {
		float light = press(canvas, index, key, x, y, keyWidth, KEY);
		int color = Colors.mix(Style.FAINT, Style.TEXT, light);
		canvas.centered(Canvas.Type.BOLD, name, x + keyWidth / 2, y + (clicks.on() ? 6 : KEY / 2), color);
		if (clicks.on()) canvas.centered(Canvas.Type.SMALL, count + " CPS", x + keyWidth / 2, y + 13.5F, color);
	}
}
