package sanadianhud.feature;

import sanadianhud.Option;

/** A smaller totem on the screen when one saves you, so you see the fight. */
public final class TotemPop extends Feature {
	private final Option.Slider size = slider("size", "Size", "How big the totem on the screen gets. 0 hides it", 0, 100, 40, "%");
	private final Option.Slider sparks = slider("sparks", "Sparks", "How long the green sparks around you last. Those of other players stay as they are", 0, 100, 40, "%");

	TotemPop() {
		super("totem", "Totem pop", "A smaller totem and fewer sparks when a totem saves you, so you still see what is going on", true);
	}

	@Override
	void register() {}

	public float size() {
		return on ? size.value() / 100F : 1;
	}

	public int sparks(int ticks) {
		return on ? ticks * sparks.value() / 100 : ticks;
	}
}
