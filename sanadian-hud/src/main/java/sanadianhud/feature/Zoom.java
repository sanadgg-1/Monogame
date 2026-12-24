package sanadianhud.feature;

import net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.util.Mth;
import sanadianhud.Option;
import sanadianhud.Smooth;

/** Look closer while a key is held. */
public final class Zoom extends Feature {
	private static final float LEAST = 1.5F;
	private static final float MOST = 40;
	private static final float SCROLL = 1.25F;

	private final Option.Slider strength = slider("strength", "Strength", "How much closer it looks at first", 2, 12, 4, "x");
	private final Option.Toggle scroll = toggle("scroll", "Scroll to zoom", "The mouse wheel zooms further in or out while you hold the key", true);
	private final Option.Toggle calm = toggle("calm", "Slower mouse", "The mouse moves slower the closer you look", true);

	private final KeyMapping key;
	private final Smooth amount = new Smooth(16);
	private float wanted;

	Zoom(KeyMapping key) {
		super("zoom", "Zoom", "Hold Z to look closer, and scroll to change how close", true);
		this.key = key;
		amount.jump(0);
	}

	@Override
	void register() {
		ClientHotbarScrollEvents.ALLOW.register((inventory, from, to, x, y) -> !test(() -> scroll(y)));
	}

	private boolean isZooming() {
		return key.isDown() && client.gui.screen() == null && client.player != null;
	}

	private boolean scroll(double by) {
		if (!isZooming() || !scroll.on()) return false;
		wanted = Math.clamp(wanted * (float) Math.pow(SCROLL, Math.signum(by)), LEAST, MOST);
		return true;
	}

	/** The field of view, narrower while zooming. Called once per frame. */
	public float fov(float fov) {
		if (!on) return fov;
		boolean zooming = isZooming();
		if (!zooming) wanted = strength.value();
		// The steps are even when the logarithm moves evenly.
		float now = (float) Math.exp(amount.to(zooming ? (float) Math.log(wanted) : 0));
		if (now <= 1) return fov;
		return (float) (2 * Math.atan(Math.tan(fov * Mth.DEG_TO_RAD / 2) / now)) * Mth.RAD_TO_DEG;
	}

	/** How much of a mouse movement counts. */
	public double mouse(double moved) {
		return on && calm.on() ? moved / Math.exp(amount.value()) : moved;
	}
}
