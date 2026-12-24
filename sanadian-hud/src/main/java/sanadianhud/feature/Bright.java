package sanadianhud.feature;

import net.minecraft.client.renderer.state.LightmapRenderState;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import sanadianhud.Option;

/** Lights up dark places. */
public final class Bright extends Feature {
	private static final Vector3fc WHITE = new Vector3f(1, 1, 1);

	private final Option.Slider strength = slider("strength", "Strength", "How bright a completely dark place gets", 10, 100, 70, "%");

	Bright() {
		super("bright", "Full brightness", "See in caves and at night without torches or potions. You can also set a key for it in Options, Controls", false);
	}

	@Override
	void register() {}

	public void light(LightmapRenderState state) {
		if (!on || !state.needsUpdate || state.nightVisionEffectIntensity >= strength.value() / 100F) return;
		state.nightVisionEffectIntensity = strength.value() / 100F;
		state.nightVisionColor = WHITE;
	}
}
