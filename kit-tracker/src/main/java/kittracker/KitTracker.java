package kittracker;

import com.mojang.blaze3d.platform.InputConstants;
import kittracker.gui.KitScreen;
import kittracker.gui.PlanHud;
import kittracker.gui.PlanScreen;
import kittracker.gui.VillagerLabels;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Plans kits, tracks progress towards them, and remembers what is in every container. */
public final class KitTracker implements ClientModInitializer {
	static final Logger LOGGER = LoggerFactory.getLogger("Kit Tracker");
	private static final Identifier FIRST = Identifier.fromNamespaceAndPath("kittracker", "first");
	private static Tracker tracker;
	private static ChestWatcher watcher;
	private static KeyMapping openKey;

	public static Tracker tracker() {
		return tracker;
	}

	/** Whether the open menu is a real container in the world, and not a server's menu made of items. */
	public static boolean isContainer(AbstractContainerMenu menu) {
		return watcher.isOpen(menu);
	}

	/** The page that the key opens: the plan, or the kit as long as it is empty. */
	public static Screen screen() {
		return tracker.kit().lines.isEmpty() ? new KitScreen() : new PlanScreen();
	}

	public static boolean isOpenKey(KeyEvent event) {
		return openKey.matches(event);
	}

	/** Runs at the end of every tick before other mods, which may close a menu as soon as it opens. */
	static void beforeOthers(ClientTickEvents.EndTick action) {
		ClientTickEvents.END_CLIENT_TICK.register(FIRST, action);
	}

	@Override
	public void onInitializeClient() {
		ClientTickEvents.END_CLIENT_TICK.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		tracker = new Tracker();
		watcher = new ChestWatcher(tracker);
		Locks.register(tracker);
		openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.kittracker.open", InputConstants.KEY_J,
				KeyMapping.Category.register(Identifier.fromNamespaceAndPath("kittracker", "main"))));

		VillagerLabels labels = new VillagerLabels();
		HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("kittracker", "highlights"), tracker.highlights()::drawOnScreen);
		HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("kittracker", "villagers"), labels::draw);
		LevelExtractionEvents.END_EXTRACTION.register(tracker.highlights()::drawInWorld);
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof AbstractContainerScreen<?> container) {
				ScreenEvents.afterForeground(screen).register((drawn, graphics, mouseX, mouseY, delta) -> tracker.highlights().drawInContainer(container, graphics));
			}
		});

		PlanHud hud = new PlanHud();
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kittracker", "plan"), hud::draw);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openKey.consumeClick()) {
				if (client.player != null && tracker.storage() != null) client.gui.setScreen(screen());
			}
			hud.tick(client);
			labels.tick(client);
			tracker.highlights().tick();
			tracker.schematics().tick();
		});

		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> tracker.join(listener.registryAccess()));
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
			if (tracker.storage() == null) return;
			watcher.finish();
			tracker.leave();
		});
	}
}
