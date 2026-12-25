package gsetrunner;

import com.mojang.blaze3d.platform.InputConstants;
import grindworker.GrindWorker;
import grindworker.Worker;
import java.util.List;
import java.util.Map;
import kittracker.gui.TrackerScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Turns a kit into finished gear with the other mods: Grind Worker walks, Stick Trader sells, Kit Autopilot buys and combines. */
public final class GsetRunner implements ClientModInitializer {
	static final Logger LOGGER = LoggerFactory.getLogger("Gset Runner");

	private static final String BARITONE = "baritone-api-fabric-1.20.0.jar";
	private static Config config;
	private static Run run;
	static KeyMapping runKey;

	public static Config config() {
		return config;
	}

	@Override
	public void onInitializeClient() {
		config = Config.load();
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("gsetrunner", "main"));
		runKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.gsetrunner.run", InputConstants.KEY_APOSTROPHE, category));
		TrackerScreen.addTab("Run", RunScreen.class, RunScreen::new);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (runKey.consumeClick()) if (client.player != null) toggle();
		});
	}

	/** Where the player is, to keep the places of every server and dimension apart. */
	static String world() {
		Minecraft client = Minecraft.getInstance();
		String server;
		if (client.getSingleplayerServer() != null) server = "world " + client.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
		else server = client.getCurrentServer() == null ? "unknown" : client.getCurrentServer().ip.toLowerCase(java.util.Locale.ROOT);
		return server + " " + client.level.dimension().identifier();
	}

	/** The places the player showed here. */
	static Map<Spot, Config.Place> places() {
		return config.placesAt(world());
	}

	/** Whether a run is going on. */
	public static boolean isRunning() {
		Worker worker = GrindWorker.worker();
		return run != null && worker.jobs().contains(run);
	}

	static void toggle() {
		if (isRunning()) {
			GrindWorker.worker().stop("");
			return;
		}
		String problem = start();
		if (problem != null) Minecraft.getInstance().player.sendOverlayMessage(Component.literal(problem));
	}

	/** Starts a run, or goes on with one. It looks at what is there, so it does not matter where the last one stopped. @return why it can't, or null */
	public static String start() {
		String off = StickTraderLink.whyOff();
		if (off != null) return off;
		String missing = whyNoBaritone();
		if (missing != null) return missing;
		Run next = new Run(config, places());
		String problem = GrindWorker.worker().start(List.of(next));
		if (problem == null) run = next;
		return problem;
	}

	/** Baritone does the walking, unless the player chose the built-in path finder. @return what to do about it, or null if it is there */
	static String whyNoBaritone() {
		if (!GrindWorker.config().baritone) return null;
		return switch (GrindWorker.pathFinder()) {
			case "Baritone" -> null;
			case "wrong Baritone" -> "Wrong Baritone: other mods can only use " + BARITONE;
			default -> "Baritone is missing: put " + BARITONE + " into your mods folder";
		};
	}

	/** What the last run could not do by itself. */
	static List<String> needsYou() {
		return run == null ? List.of() : run.needsYou();
	}

	static String keyName() {
		return runKey.getTranslatedKeyMessage().getString();
	}
}
