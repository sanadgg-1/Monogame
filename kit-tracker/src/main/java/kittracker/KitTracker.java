package kittracker;

import com.mojang.blaze3d.platform.InputConstants;
import kittracker.gui.KitScreen;
import kittracker.gui.PlanHud;
import kittracker.gui.PlanScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Plans kits, tracks progress towards them, and remembers what is in every container. */
public final class KitTracker implements ClientModInitializer {
	static final Logger LOGGER = LoggerFactory.getLogger("Kit Tracker");
	private static Tracker tracker;
	private static KeyMapping openKey;

	public static Tracker tracker() {
		return tracker;
	}

	public static boolean isOpenKey(KeyEvent event) {
		return openKey.matches(event);
	}

	@Override
	public void onInitializeClient() {
		tracker = new Tracker();
		ChestWatcher watcher = new ChestWatcher(tracker);
		openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.kittracker.open", InputConstants.KEY_J,
				KeyMapping.Category.register(Identifier.fromNamespaceAndPath("kittracker", "main"))));

		PlanHud hud = new PlanHud();
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kittracker", "plan"), hud::draw);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openKey.consumeClick()) {
				if (client.player != null && tracker.storage() != null) client.gui.setScreen(tracker.kit().lines.isEmpty() ? new KitScreen() : new PlanScreen());
			}
			hud.tick(client);
		});

		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> tracker.join(listener.registryAccess()));
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
			if (tracker.storage() == null) return;
			watcher.finish();
			tracker.leave();
		});
	}
}
