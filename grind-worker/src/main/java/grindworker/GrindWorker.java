package grindworker;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Does the boring jobs of a survival world, one after the other. */
public final class GrindWorker implements ClientModInitializer {
	static final Logger LOGGER = LoggerFactory.getLogger("Grind Worker");

	private static Config config;
	private static Worker worker;
	/** The server that the player is on, or null in the menus. */
	private static String server;
	static KeyMapping menuKey;
	static KeyMapping putAwayKey;

	public static Config config() {
		return config;
	}

	public static Worker worker() {
		return worker;
	}

	/** Who finds the way: "Baritone", "built in", or "wrong Baritone" for the version that other mods can't use. */
	public static String pathFinder() {
		return Walker.finder(config);
	}

	static String server() {
		return server;
	}

	/** Whether jobs may run on this server. */
	public static boolean isOn() {
		return server != null && config.isOn(server);
	}

	@Override
	public void onInitializeClient() {
		config = Config.load();
		worker = new Worker(config);
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("grindworker", "main"));
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.grindworker.menu", InputConstants.KEY_X, category));
		putAwayKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.grindworker.put_away", InputConstants.KEY_LBRACKET, category));

		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			if (Walker.hasBaritone()) BaritoneGuide.endWithGame();
		});
		ClientTickEvents.START_CLIENT_TICK.register(client -> worker.body().turnTick());
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			LocalPlayer player = client.player;
			if (player == null) server = null;
			else if (server == null) joined(client, player);
			while (menuKey.consumeClick()) {
				if (player == null) continue;
				if (worker.isBusy()) worker.stop("");
				else client.gui.setScreen(new WorkerScreen());
			}
			while (putAwayKey.consumeClick()) {
				if (player == null) continue;
				String problem = worker.start(List.of(new PutAway(false)));
				if (problem != null) worker.show(problem);
			}
			worker.tick();
		});
	}

	private static void joined(Minecraft client, LocalPlayer player) {
		server = client.getCurrentServer() == null ? "singleplayer" : Config.host(client.getCurrentServer().ip);
		if (Config.isStrict(server) && !isOn()) {
			player.sendSystemMessage(Component.literal("Grind Worker is off here, because " + server + " does not allow mods that play for you."));
		}
	}

	static String keyName(KeyMapping key) {
		return key.getTranslatedKeyMessage().getString();
	}
}
