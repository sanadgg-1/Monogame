package autoreplant;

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

/** Settings saved in config/autoreplant.json. */
final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Servers whose rules ban mods that place blocks for the player. The mod starts switched off there. */
	private static final List<String> STRICT_SERVERS = List.of("donutsmp.net");

	/** For servers that are not in the list below. */
	boolean enabled = true;
	/** What the key was set to on each server. */
	Map<String, Boolean> servers = new TreeMap<>();
	/** Uses bone meal from the inventory on new saplings until the tree stands. */
	boolean boneMeal = false;
	/** Says above the hotbar how many were planted and how many are left. */
	boolean messages = true;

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
		return FabricLoader.getInstance().getConfigDir().resolve("autoreplant.json");
	}

	static Config load() {
		if (Files.exists(file())) {
			try {
				Config saved = GSON.fromJson(Files.readString(file()), Config.class);
				if (saved != null) {
					if (saved.servers == null) saved.servers = new TreeMap<>();
					return saved;
				}
			} catch (IOException | JsonParseException e) {
				AutoReplant.LOGGER.warn("Could not read {}, using the defaults", file(), e);
			}
		}
		return new Config();
	}

	void save() {
		try {
			Files.writeString(file(), GSON.toJson(this));
		} catch (IOException e) {
			AutoReplant.LOGGER.warn("Could not save {}", file(), e);
		}
	}
}
