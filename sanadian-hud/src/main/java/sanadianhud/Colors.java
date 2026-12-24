package sanadianhud;

/** Small helpers for 0xAARRGGBB colours. */
public final class Colors {
	private Colors() {}

	public static int mix(int from, int to, float amount) {
		float t = Math.clamp(amount, 0F, 1F);
		int mixed = 0;
		for (int shift = 0; shift < 32; shift += 8) {
			int a = from >>> shift & 0xFF;
			int b = to >>> shift & 0xFF;
			mixed |= Math.round(a + (b - a) * t) << shift;
		}
		return mixed;
	}

	/** The same colour with its opacity multiplied. */
	public static int fade(int color, float alpha) {
		return Math.round((color >>> 24) * Math.clamp(alpha, 0F, 1F)) << 24 | color & 0xFFFFFF;
	}

	/** Green when full, yellow in the middle, red when empty. */
	public static int health(float fraction) {
		return fraction > 0.5F ? mix(Style.MEDIUM, Style.GOOD, (fraction - 0.5F) * 2) : mix(Style.BAD, Style.MEDIUM, fraction * 2);
	}
}
