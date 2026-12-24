package sanadianhud.feature;

import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/** Keeps everything that clicks for the player off where the rules ban it. */
public final class Strict extends Feature {
	/** Servers whose rules ban mods that click for the player. */
	private static final List<String> SERVERS = List.of("donutsmp.net");

	private String address = "";
	private boolean strict;

	Strict() {
		super("strict", "Off on strict servers", "Sort and move, hotbar refill and best tool do nothing on servers known to ban mods that click for you, such as DonutSMP. For other servers, read the rules yourself", true);
	}

	@Override
	void register() {
		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> client.execute(() -> {
			Player player = client.player;
			if (player != null && isHere()) player.sendSystemMessage(Component.literal("Sanadian HUD: sorting, hotbar refill and best tool are off here, because " + host(address) + " does not allow mods that click for you."));
		}));
	}

	/** Whether the player is on such a server now. */
	boolean isHere() {
		if (!on) return false;
		ServerData server = client.getCurrentServer();
		String now = server == null ? "" : server.ip;
		if (!now.equals(address)) {
			address = now;
			String host = host(now);
			strict = SERVERS.stream().anyMatch(name -> host.equals(name) || host.endsWith("." + name));
		}
		return strict;
	}

	/** The name of a server without the port. */
	private static String host(String address) {
		String host = address.strip().toLowerCase(Locale.ROOT);
		int port = host.lastIndexOf(':');
		return port >= 0 && host.indexOf(':') == port ? host.substring(0, port) : host;
	}
}
