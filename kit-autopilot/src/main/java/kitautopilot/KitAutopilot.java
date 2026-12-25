package kitautopilot;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.function.Predicate;
import kittracker.KitTracker;
import kittracker.Offer;
import kittracker.Things;
import kittracker.Tracker;
import kittracker.gui.TrackerScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Does the clicking for the Kit Tracker plan. Every part can be switched off. */
public final class KitAutopilot implements ClientModInitializer {
	static final Logger LOGGER = LoggerFactory.getLogger("Kit Autopilot");

	private static final long MESSAGE_MILLIS = 5000;
	/** Stick Trader crafts between screens. It waits while this is true. */
	private static final String PAUSE_STICK_TRADER = "sticktrader:pause";

	private static Config config;
	private static String lastMessage = "";
	private static long saidAt;
	private static AbstractContainerMenu saidIn;
	/** The server that the player is on, or null in the menus. */
	private static String server;
	/** Another mod wants the logs left as they are. */
	static boolean holdsSticks;
	/** Another mod is at everything that opens. */
	static boolean paused;
	/** Trades that another mod wants done now, or null for all that the plan asks for. */
	static Predicate<Offer> onlyTrades;
	private static Predicate<LocalPlayer> working = player -> false;
	private static Workshop workshop;
	static KeyMapping rollKey;
	static KeyMapping packKey;

	static Config config() {
		return config;
	}

	/** Null in the menus. */
	static String server() {
		return server;
	}

	static String lastMessage() {
		return lastMessage;
	}

	/** Whether any part is still busy with what is open, or between two containers. */
	static boolean isWorking(LocalPlayer player) {
		return isOn() && !paused && working.test(player);
	}

	static Workshop workshop() {
		return workshop;
	}

	static boolean isOn() {
		return server != null && config.isOn(server);
	}

	@Override
	public void onInitializeClient() {
		config = Config.load();
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("kitautopilot", "main"));
		rollKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.kitautopilot.roll", InputConstants.KEY_K, category));
		packKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.kitautopilot.pack", InputConstants.KEY_B, category));
		TrackerScreen.addTab("Autopilot", AutopilotScreen.class, AutopilotScreen::new);

		Clicks clicks = new Clicks(config);
		Roller roller = new Roller(config, clicks);
		Buyer buyer = new Buyer(config, clicks, roller);
		workshop = new Workshop(config, clicks);
		Brewer brewer = new Brewer(config, clicks);
		Packer packer = new Packer(config, clicks);
		Crafter crafter = new Crafter(config, clicks);
		Smelter smelter = new Smelter(config, clicks);
		Enchanter enchanter = new Enchanter(config, clicks);
		working = player -> buyer.isWorking(player) || workshop.isWorking() || brewer.isWorking(player) || smelter.isWorking(player) || crafter.isWorking(player) || enchanter.isWorking(player) || roller.isRolling();

		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof AbstractContainerScreen<?> container) ScreenEvents.afterForeground(screen).register((drawn, graphics, mouseX, mouseY, delta) -> drawMessage(container, graphics));
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide()) buyer.clicked(entity, player.isShiftKeyDown());
			return InteractionResult.PASS;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide()) {
				workshop.clicked(hit.getBlockPos(), player.isShiftKeyDown());
				brewer.clicked(hit.getBlockPos(), player.isShiftKeyDown());
				crafter.clicked(player.isShiftKeyDown());
				smelter.clicked(hit.getBlockPos(), player.isShiftKeyDown());
				enchanter.clicked(player.isShiftKeyDown());
			}
			return InteractionResult.PASS;
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			LocalPlayer player = client.player;
			if (player == null) server = null;
			else if (server == null) joined(client, player);
			if (player == null || tracker().storage() == null || player.isSpectator() || !player.isAlive() || !isOn() || paused) {
				while (rollKey.consumeClick()) if (player != null && !isOn()) say("Kit Autopilot", "off on this server. Switch it on in Kit Tracker, tab Autopilot");
				clicks.reset();
				buyer.stop();
				workshop.stop();
				brewer.stop();
				packer.stop();
				roller.stop();
				crafter.stop();
				smelter.stop();
				enchanter.stop();
				FabricLoader.getInstance().getObjectShare().put(PAUSE_STICK_TRADER, holdsSticks);
				return;
			}
			clicks.tick();
			while (rollKey.consumeClick()) roller.toggle(client);
			roller.tick(client, player);
			buyer.tick(client, player);
			workshop.tick(client, player);
			packer.tick(player);
			brewer.tick(client, player);
			smelter.tick(client, player);
			crafter.tick(player);
			enchanter.tick(player);
			if (!roller.isRolling() && !brewer.isActive() && !smelter.isActive()) buyer.walkPast(client, player);
			FabricLoader.getInstance().getObjectShare().put(PAUSE_STICK_TRADER, holdsSticks || buyer.isBusy() || roller.isRolling() || brewer.isActive() || smelter.isActive());
		});
	}

	private static void joined(Minecraft client, LocalPlayer player) {
		server = client.getCurrentServer() == null ? "singleplayer" : Config.host(client.getCurrentServer().ip);
		if (Config.isStrict(server) && !isOn()) {
			player.sendSystemMessage(Component.literal("Kit Autopilot is off here, because " + server + " does not allow mods that click for you."));
		}
	}

	static Tracker tracker() {
		return KitTracker.tracker();
	}

	static String keyName(KeyMapping key) {
		return key.getTranslatedKeyMessage().getString();
	}

	/** What players call the item with this planner key. */
	static String name(String key) {
		return Things.name(key, tracker().registries());
	}

	static void say(String who, String message) {
		lastMessage = who + ": " + message;
		saidAt = System.currentTimeMillis();
		saidIn = Minecraft.getInstance().player.containerMenu;
		Minecraft.getInstance().player.sendOverlayMessage(Component.literal(lastMessage));
	}

	/** Messages above the hotbar are hard to read behind an open container, so they show above it too. */
	private static void drawMessage(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
		if (System.currentTimeMillis() - saidAt > MESSAGE_MILLIS || screen.getMenu() != saidIn) return;
		Font font = Minecraft.getInstance().font;
		List<FormattedCharSequence> lines = font.split(Component.literal(lastMessage), screen.width - 16);
		int width = lines.stream().mapToInt(font::width).max().orElse(0);
		int x = (screen.width - width) / 2;
		int y = Math.max(3, screen.topPos - 4 - 10 * lines.size());
		graphics.fill(x - 4, y - 3, x + width + 4, y + 10 * lines.size() + 1, 0xD0101010);
		for (FormattedCharSequence line : lines) {
			graphics.text(font, line, x, y, 0xFFFFE155);
			y += 10;
		}
	}

	/** Also stays in the chat, for things the player may have to act on later. */
	static void sayInChat(String who, String message) {
		say(who, message);
		Minecraft.getInstance().player.sendSystemMessage(Component.literal(who + ": " + message));
	}
}
