package gsetrunner;

import com.mojang.blaze3d.platform.InputConstants;
import grindworker.GrindWorker;
import grindworker.Worker;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import kittracker.KitTracker;
import kittracker.gui.TrackerScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The macro: turns emeralds into more emeralds, and a kit into finished gear. Grind Worker walks, Stick Trader sells, Kit Autopilot buys and combines, and all of them are inside this jar. */
public final class GsetRunner implements ClientModInitializer {
	static final Logger LOGGER = LoggerFactory.getLogger(Run.NAME);

	/** The oldest one that the Baritone inside this mod runs on. */
	private static final String LOADER = "0.19.3";
	private static Config config;
	/** A villager further away than this is no reason to set up the hall here. */
	private static final int HALL_SEARCH = 64;
	private static final int WORKSHOP_SEARCH = 32;
	private static final int WORKSHOP_HEIGHT = 12;
	private static Run run;
	/** While the player gets to know the villagers. The run starts afterwards. */
	private static HandIndex handIndex;
	static KeyMapping runKey;
	static KeyMapping menuKey;

	public static Config config() {
		return config;
	}

	@Override
	public void onInitializeClient() {
		config = Config.load();
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("gsetrunner", "main"));
		runKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.gsetrunner.run", InputConstants.KEY_APOSTROPHE, category));
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.gsetrunner.menu", InputConstants.KEY_PERIOD, category));
		TrackerScreen.addLink("Macro", MacroScreen::new);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("gsetrunner", "panel"), new Panel()::draw);
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof AbstractContainerScreen<?>) ScreenKeyboardEvents.allowKeyPress(screen).register((pressedIn, event) -> !stopsWith(event));
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (runKey.consumeClick()) if (client.player != null) toggle();
			while (menuKey.consumeClick()) if (client.player != null && KitTracker.tracker().storage() != null) client.gui.setScreen(new MacroScreen());
			if (client.player == null || KitTracker.tracker().storage() == null) handIndex = null;
			if (handIndex == null || handIndex.tick()) return;
			boolean anyone = handIndex.all() > 0;
			endHandIndex();
			if (anyone) say(launch());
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

	/** The run that is going on, or null. */
	static Run run() {
		return isRunning() ? run : null;
	}

	/** Not null while the player is asked to click the villagers. */
	static HandIndex handIndex() {
		return handIndex;
	}

	static void toggle() {
		if (isActive()) stop();
		else say(start());
	}

	/**
	 * The game takes no keys to walk or of mods while a chest or a villager is open, and the macro has one open most of the
	 * time.
	 */
	private static boolean stopsWith(KeyEvent event) {
		Options options = Minecraft.getInstance().options;
		if (isRunning() && Stream.of(options.keyUp, options.keyDown, options.keyLeft, options.keyRight).anyMatch(key -> key.matches(event))) {
			GrindWorker.worker().stop("you moved");
			return true;
		}
		if (!isActive() || !runKey.matches(event)) return false;
		stop();
		return true;
	}

	/** Whether it is running or waits for the player to click the villagers. */
	static boolean isActive() {
		return isRunning() || handIndex != null;
	}

	static void stop() {
		if (handIndex != null) endHandIndex();
		if (isRunning()) GrindWorker.worker().stop("");
	}

	private static void endHandIndex() {
		handIndex.end();
		handIndex = null;
	}

	private static void say(String problem) {
		if (problem != null) Minecraft.getInstance().player.sendSystemMessage(Component.literal("[" + Run.NAME + "] " + problem));
	}

	/** Starts a run, or goes on with one. It looks at what is there, so it does not matter where the last one stopped. @return why it can't, or null */
	public static String start() {
		String off = config.usesPanes() ? null : StickTraderLink.whyOff();
		if (off != null) return off;
		String missing = whyNoBaritone();
		if (missing != null) return missing;
		findPlaces();
		// Said right away, and not only after everyone was clicked.
		String why = KitTracker.tracker().storage() == null ? "Join a world first" : new Run(config, places()).whyNot();
		if (why != null) return Panel.capital(why);
		Config.Place hall = places().get(Spot.VILLAGERS);
		if (config.indexByHand && hall != null) {
			handIndex = new HandIndex(hall.pos(), config.hallRange, config.macro == Config.Macro.EMERALDS ? Sellers::isForPanes : any -> true);
			if (handIndex.known() < handIndex.all()) return null;
			endHandIndex();
		}
		return launch();
	}

	/** Fills in what the player has not shown yet, as far as there can be no doubt. */
	private static void findPlaces() {
		Map<Spot, Config.Place> places = places();
		LocalPlayer player = Minecraft.getInstance().player;
		if (!places.containsKey(Spot.VILLAGERS)) {
			Sellers.nearby(player.blockPosition(), HALL_SEARCH).stream().min(Comparator.comparingDouble(player::distanceToSqr)).ifPresent(villager -> {
				boolean inside = villager.closerThan(player, config.hallRange / 2.0);
				found(places, Spot.VILLAGERS, inside ? player.blockPosition() : villager.blockPosition());
			});
		}
		if (!places.containsKey(Spot.WORKSHOP)) {
			BlockPos feet = player.blockPosition();
			BlockPos.betweenClosedStream(feet.offset(-WORKSHOP_SEARCH, -WORKSHOP_HEIGHT, -WORKSHOP_SEARCH), feet.offset(WORKSHOP_SEARCH, WORKSHOP_HEIGHT, WORKSHOP_SEARCH))
					.filter(pos -> player.level().getBlockState(pos).is(BlockTags.ANVIL)).map(BlockPos::immutable).min(Comparator.comparingDouble(feet::distSqr)).ifPresent(anvil -> found(places, Spot.WORKSHOP, anvil));
		}
	}

	private static void found(Map<Spot, Config.Place> places, Spot spot, BlockPos pos) {
		places.put(spot, new Config.Place(pos.getX(), pos.getY(), pos.getZ(), 0, 0));
		config.save();
		Minecraft.getInstance().player.sendSystemMessage(Component.literal("[" + Run.NAME + "] Uses " + spot.name + " at " + pos.toShortString() + ". To change that, press \"" + name(menuKey) + "\" and open Places"));
	}

	private static String launch() {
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
			case "wrong Baritone" -> "Take the other Baritone out of your mods folder. The right one is inside this mod";
			default -> "Baritone needs Fabric Loader " + LOADER + " or newer. Update the loader, or press \"" + name(menuKey) + "\" and switch off Walk with Baritone in the settings";
		};
	}

	/** What the last run could not do by itself. */
	static List<String> needsYou() {
		return run == null ? List.of() : run.needsYou();
	}

	static String name(KeyMapping key) {
		return key.getTranslatedKeyMessage().getString();
	}
}
