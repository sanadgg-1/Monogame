package grindbrain;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import grindbrain.claude.Claude;
import grindbrain.claude.KeyFile;
import grindbrain.gui.BrainScreen;
import grindbrain.link.Links;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** A window and a command that take orders and questions in plain words. */
public final class GrindBrain implements ClientModInitializer {
	static final Logger LOGGER = LoggerFactory.getLogger("Grind Brain");

	private static Brain brain;
	private static KeyMapping key;
	/** The chat closes after a command, so the window opens a tick later. */
	private static boolean opens;

	/** Null until the game has started. */
	public static Brain brain() {
		return brain;
	}

	@Override
	public void onInitializeClient() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.grindbrain.open", InputConstants.KEY_SEMICOLON, KeyMapping.Category.register(Identifier.fromNamespaceAndPath("grindbrain", "main"))));
		// The other mods are ready by then.
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
			KeyFile file = new KeyFile(FabricLoader.getInstance().getConfigDir().resolve("grindbrain-key.txt"));
			brain = new Brain(Config.load(), new Links(), new Claude(() -> System.getProperty("grindbrain.api", "https://api.anthropic.com"), file), new Window(client));
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal("brain").executes(command -> {
			opens = true;
			return 1;
		}).then(ClientCommands.argument("order", StringArgumentType.greedyString()).executes(command -> {
			brain.hear(StringArgumentType.getString(command, "order"));
			return 1;
		}))));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (key.consumeClick()) opens = true;
			if (opens && client.player != null) client.gui.setScreen(new BrainScreen(brain));
			opens = false;
		});
	}

	/** Chat lines while the window is closed. */
	private record Window(Minecraft client) implements Brain.Outside {
		@Override
		public void tell(Brain.Entry entry) {
			if (client.player == null || client.gui.screen() instanceof BrainScreen) return;
			ChatFormatting color = entry.who() == Brain.Who.PROBLEM ? ChatFormatting.RED : ChatFormatting.WHITE;
			client.player.sendSystemMessage(Component.literal("[Grind Brain] ").withStyle(ChatFormatting.AQUA).append(Component.literal(entry.text()).withStyle(color)));
			if (brain.talk().question() != null) client.player.sendSystemMessage(Component.literal("Press " + key.getTranslatedKeyMessage().getString() + " to answer, or type /brain yes or /brain no.").withStyle(ChatFormatting.GRAY));
		}

		@Override
		public void started() {
			if (client.gui.screen() instanceof BrainScreen) client.gui.setScreen(null);
		}
	}
}
