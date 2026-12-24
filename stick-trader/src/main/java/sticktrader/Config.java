package sticktrader;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.loader.api.FabricLoader;

/** Settings saved in config/sticktrader.json. Re-read every time the mod is switched on. */
final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Servers whose rules ban mods that click for the player. The mod starts switched off there. */
	private static final List<String> STRICT_SERVERS = List.of("donutsmp.net");

	/** For servers that are not in the list below. */
	boolean enabled = true;
	/** What the key was set to on each server. */
	Map<String, Boolean> servers = new TreeMap<>();
	/** Opens every fletcher in reach by itself. */
	boolean walkPast = false;
	/** Only turn logs into sticks this close to a fletcher, in blocks. 0 means anywhere. */
	int convertRange = 16;
	/** Stop after this many stick trades per fletcher per restock. 0 means sell out. 8 of 16 keeps the price at 32. */
	int maxTradesPerRestock = 0;
	/** Skip fletchers asking for more sticks than this. */
	int maxSticksPerEmerald = 64;
	/** How fast the mod may click. Paper kicks players who send too many packets. */
	int packetsPerSecond = 25;

	/** The name of a server without the port. */
	static String host(String address) {
		String host = address.strip().toLowerCase(Locale.ROOT);
		int port = host.lastIndexOf(':');
		// Not the colons of a bare IPv6 address.
		return port >= 0 && (host.indexOf(':') == port || host.startsWith("[")) && port > host.lastIndexOf(']') ? host.substring(0, port) : host;
	}

	static boolean isStrict(String server) {
		return STRICT_SERVERS.stream().anyMatch(strict -> server.equals(strict) || server.endsWith("." + strict));
	}

	boolean isOn(String server) {
		return servers.getOrDefault(server, enabled && !isStrict(server));
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("sticktrader.json");
	}

	static Config load() {
		Config config = new Config();
		if (Files.exists(file())) {
			try {
				Config saved = GSON.fromJson(Files.readString(file()), Config.class);
				if (saved != null) config = saved;
				if (config.servers == null) config.servers = new TreeMap<>();
			} catch (IOException | JsonParseException e) {
				StickTrader.LOGGER.warn("Could not read {}, using the defaults", file(), e);
				return config;
			}
		}
		config.save();
		return config;
	}

	void save() {
		try {
			Files.writeString(file(), GSON.toJson(this));
		} catch (IOException e) {
			StickTrader.LOGGER.warn("Could not save {}", file(), e);
		}
	}
}
