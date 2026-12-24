package sanadianhud;

import net.minecraft.util.Util;

/** A number that glides to where it should be, at the same speed on every frame rate. */
public final class Smooth {
	private static long lastFrame;
	private static float seconds;

	private final float speed;
	private float value;
	private boolean started;

	public Smooth(float speed) {
		this.speed = speed;
	}

	/** Call once per frame. */
	static void nextFrame() {
		long now = Util.getMillis();
		seconds = Math.min(0.25F, (now - lastFrame) / 1000F);
		lastFrame = now;
	}

	public float to(float target) {
		if (!started || !SanadianHud.style().motion.on()) {
			value = target;
			started = true;
			return value;
		}
		value += (target - value) * (1 - (float) Math.exp(-seconds * speed));
		if (Math.abs(target - value) < 0.002F) value = target;
		return value;
	}

	public void jump(float value) {
		this.value = value;
		started = true;
	}

	public float value() {
		return value;
	}
}
