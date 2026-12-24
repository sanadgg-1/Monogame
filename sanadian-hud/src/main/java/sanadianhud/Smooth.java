package sanadianhud;

/**
 * A number that glides to where it should be. It moves like a spring that never swings past its goal: it speeds
 * up and slows down without a jolt, also when the goal changes on the way, and looks the same on every frame rate.
 */
public final class Smooth {
	/** A single slow frame counts for no more than this, or it would swallow a whole animation. */
	private static final double LONGEST = 1 / 30.0;
	/** Makes a spring take about as long as something that only slows down. */
	private static final double STIFFER = 1.8;
	private static final double NEAR = 0.001;

	private static long time = System.nanoTime();
	private static double seconds;
	private static double usualSeconds = 1 / 60.0;
	private static long frame;
	private static long checkedFrame = -1;

	private final double speed;
	private double value;
	private double velocity;
	private long usedIn = -2;

	public Smooth(float speed) {
		this.speed = STIFFER * speed;
	}

	/** Call at the start of every frame, so everything in it moves by the same amount. */
	public static void nextFrame() {
		long now = System.nanoTime();
		advance(Math.min(0.25, (now - time) / 1e9));
		time = now;
	}

	private static void advance(double passed) {
		seconds = Math.min(passed, Math.max(LONGEST, 2 * usualSeconds));
		usualSeconds += (passed - usualSeconds) * 0.1;
		frame++;
	}

	/** Call once per frame in the world. Does what {@link #nextFrame} should have done if another mod got in its way. */
	static void checkFrame() {
		if (frame == checkedFrame) nextFrame();
		checkedFrame = frame;
	}

	public static long frame() {
		return frame;
	}

	/** How far a movement that repeats is right now, from 0 to 1. */
	public static float cycle(float millis) {
		return (float) (time / 1e6 % millis / millis);
	}

	/** Goes from 0 to 1 and back, once in this time. */
	public static float wave(float millis) {
		return (float) (0.5 - 0.5 * Math.cos(cycle(millis) * 2 * Math.PI));
	}

	/** Moves on once per frame. Whatever was not on the screen a moment ago starts at its goal. */
	public double glide(double target) {
		if (!SanadianHud.style().motion.on() || usedIn < frame - 1) {
			value = target;
			velocity = 0;
		} else if (usedIn < frame) {
			double away = value - target;
			double push = (velocity + speed * away) * seconds;
			double left = Math.exp(-speed * seconds);
			value = target + (away + push) * left;
			velocity = (velocity - speed * push) * left;
			if (Math.abs(value - target) < NEAR && Math.abs(velocity) < speed * NEAR) {
				value = target;
				velocity = 0;
			}
		}
		usedIn = frame;
		return value;
	}

	public float to(float target) {
		return (float) glide(target);
	}

	/** Starts from here. */
	public void jump(double value) {
		this.value = value;
		velocity = 0;
		usedIn = frame;
	}

	/** Starts from here at full speed, for what should be seen right away. */
	public void enter(double from, double to) {
		jump(from);
		velocity = speed * (to - from);
	}

	/** Moves it without a change to its speed. */
	public void push(double by) {
		value += by;
		usedIn = frame;
	}

	public float value() {
		return (float) value;
	}
}
