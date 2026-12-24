package kitautopilot;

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

/** What is switched on, saved in config/kitautopilot.json. */
final class Config {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("kitautopilot.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Servers whose rules ban mods that click for the player. Everything starts switched off there. */
	private static final List<String> STRICT_SERVERS = List.of("donutsmp.net");

	/** What the player chose for a server. Others are on, unless they are strict. */
	Map<String, Boolean> servers = new TreeMap<>();
	boolean buyer = true;
	/** Opens villagers in reach that sell or buy something for the plan. */
	boolean walkPast = false;
	boolean crafter = true;
	boolean smelter = true;
	boolean enchanter = true;
	/** Also put plain books in the enchanting table. */
	boolean enchantBooks = false;
	boolean workshop = true;
	boolean packer = true;
	boolean brewer = true;
	boolean roller = true;
	static final int NO_LIMIT = 0;
	static final int MOST = 64;

	/** Trades that cost more emeralds per item are left alone. */
	int buyLimit = NO_LIMIT;
	/** Book to roll for, such as {@code minecraft:enchanted_book{minecraft:mending/1}}, or empty for any the plan needs. */
	String rollFor = "";
	/** Books that cost more emeralds are rolled away. */
	int maxRollPrice = 30;
	int packetsPerSecond = 25;

	static boolean isTooDear(double price, int limit) {
		return limit != NO_LIMIT && price > limit;
	}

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
		return servers.getOrDefault(server, !isStrict(server));
	}

	static Config load() {
		if (Files.exists(FILE)) {
			try {
				Config config = GSON.fromJson(Files.readString(FILE), Config.class);
				if (config != null) {
					config.packetsPerSecond = Math.clamp(config.packetsPerSecond, 5, 200);
					config.buyLimit = Math.clamp(config.buyLimit, NO_LIMIT, MOST);
					config.maxRollPrice = Math.clamp(config.maxRollPrice, NO_LIMIT, MOST);
					if (config.rollFor == null) config.rollFor = "";
					if (config.servers == null) config.servers = new TreeMap<>();
					return config;
				}
			} catch (IOException | JsonParseException e) {
				KitAutopilot.LOGGER.warn("Could not read {}, using the defaults", FILE, e);
			}
		}
		return new Config();
	}

	void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			KitAutopilot.LOGGER.warn("Could not save {}", FILE, e);
		}
	}
}
