package sanadianhud.feature;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import sanadianhud.Option;

/** Back to the server with one click after the connection was lost. */
public final class Reconnect extends Feature {
	private static final int WIDTH = 200;
	private static final int HEIGHT = 20;
	private static final int GAP = 4;
	private static final int MOST_TRIES = 5;

	private final Option.Toggle itself = toggle("itself", "By itself", "Reconnects on its own after a few seconds. It gives up after 5 tries", false);
	private final Option.Slider seconds = slider("seconds", "Wait", "How long it waits before it reconnects by itself", 3, 60, 10, " s");

	private ServerAddress address;
	private ServerData server;
	private int tries;

	Reconnect() {
		super("reconnect", "Reconnect", "A button to go straight back to the server after you were disconnected", true);
	}

	@Override
	void register() {
		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> tries = 0);
		ScreenEvents.AFTER_INIT.register((client, opened, width, height) -> {
			if (on && server != null && opened instanceof DisconnectedScreen screen) add(screen);
		});
	}

	/** The player goes to a server. */
	public void onConnect(ServerAddress address, ServerData server) {
		this.address = address;
		this.server = server;
	}

	private void add(DisconnectedScreen screen) {
		AbstractWidget above = Screens.getWidgets(screen).stream().filter(widget -> widget instanceof Button).reduce((first, last) -> last).orElse(null);
		if (above == null) return;
		Button button = Button.builder(Component.literal("Reconnect"), clicked -> {
			tries = 0;
			connect();
		}).size(WIDTH, HEIGHT).build();
		Screens.getWidgets(screen).add(button);
		long opened = Util.getMillis();
		boolean countsDown = itself.on() && tries < MOST_TRIES;
		ScreenEvents.beforeExtract(screen).register((drawn, graphics, mouseX, mouseY, delta) -> {
			button.setPosition(above.getX() + (above.getWidth() - WIDTH) / 2, above.getY() + above.getHeight() + GAP);
			if (countsDown) button.setMessage(Component.literal("Reconnect (" + left(opened) + ")"));
		});
		ScreenEvents.afterTick(screen).register(ticked -> {
			if (!countsDown || left(opened) > 0 || client.gui.screen() != screen) return;
			tries++;
			connect();
		});
	}

	private long left(long since) {
		return Math.max(0, Math.ceilDiv(seconds.value() * 1000L - (Util.getMillis() - since), 1000L));
	}

	private void connect() {
		ConnectScreen.startConnecting(new JoinMultiplayerScreen(new TitleScreen()), client, address, server, false, null);
	}
}
