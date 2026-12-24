package sanadianhud.feature;

import sanadianhud.Option;

/** Lower flames when you burn, so you see where you go. */
public final class LowFire extends Feature {
	private static final float WHOLE = 0.5F;

	private final Option.Slider lower = slider("lower", "Lower by", "How far down the flames go", 10, 100, 50, "%");

	LowFire() {
		super("fire", "Low fire", "The flames on your screen are lower when you burn", true);
	}

	@Override
	void register() {}

	/** How far down, in the size of the screen. */
	public float shift() {
		return on ? WHOLE * lower.value() / 100F : 0;
	}
}
