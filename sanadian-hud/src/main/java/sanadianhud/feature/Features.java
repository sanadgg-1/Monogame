package sanadianhud.feature;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;

/** Everything that makes playing easier. */
public final class Features {
	private final KeyMapping brightKey;

	public final Locks locks = new Locks();
	public final Finder finder = new Finder();
	public final Sorting sorting;
	public final Refill refill = new Refill(locks);
	public final Preview preview = new Preview();
	public final Facts facts = new Facts();
	public final Saver saver = new Saver();
	public final BestTool bestTool = new BestTool(saver);
	public final LightLevels lightLevels;
	public final Zoom zoom;
	public final Bright bright = new Bright();
	public final BlockFrame blockFrame = new BlockFrame();
	public final LowFire lowFire = new LowFire();
	public final Places places;
	public final Reconnect reconnect = new Reconnect();

	public Features(KeyMapping.Category category) {
		sorting = new Sorting(key("sort", InputConstants.KEY_R, category), locks, finder);
		zoom = new Zoom(key("zoom", InputConstants.KEY_Z, category));
		places = new Places(key("places", InputConstants.KEY_Y, category));
		lightLevels = new LightLevels(key("light", InputConstants.KEY_F7, category));
		brightKey = key("bright", InputConstants.UNKNOWN.getValue(), category);
	}

	private static KeyMapping key(String name, int standard, KeyMapping.Category category) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.sanadianhud." + name, standard, category));
	}

	public List<Feature> all() {
		return List.of(locks, finder, sorting, refill, preview, facts, saver, bestTool, lightLevels, zoom, bright, blockFrame, lowFire, places, reconnect);
	}

	/** The slot lock comes first, so its clicks do not reach the rest. */
	public void register() {
		Containers.register();
		all().forEach(Feature::register);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (brightKey.consumeClick()) {
				if (client.player == null) continue;
				bright.on = !bright.on;
				client.player.sendOverlayMessage(Component.literal(bright.on ? "Full brightness on" : "Full brightness off"));
			}
		});
	}
}
