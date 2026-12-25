package grindworker;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import net.fabricmc.loader.api.FabricLoader;

/** What the player chose, saved in config/grindworker.json. */
public final class Config {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("grindworker.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Servers whose rules ban mods that play for you. Jobs start switched off there. */
	private static final List<String> STRICT_SERVERS = List.of("donutsmp.net");

	/** What the player chose for a server. Others are on, unless they are strict. */
	public Map<String, Boolean> servers = new TreeMap<>();

	// Looking after the player
	public boolean stopWhenHurt = true;
	/** In half hearts. */
	public int minHealth = 10;
	public boolean stopNearPlayers = true;
	public int playerRange = 32;
	/** Players who may come close. */
	public Set<String> friends = new TreeSet<>();
	public boolean eat = true;
	/** Uses a tool has left when it goes back in the bag. */
	public int spareTool = 10;
	public boolean sprint = true;
	/** Baritone finds the way, if it is installed. */
	public boolean baritone = true;
	public int clicksPerSecond = 25;

	// Build
	public int blocksPerSecond = 5;
	/** Takes away blocks that stand where the schematic wants another one. */
	public boolean clearFirst = false;
	/** Climbs on spare blocks to reach high places, and takes them away again. */
	public boolean towers = true;
	/** Puts a spare block beside a place that has nothing to click against, and takes it away again. */
	public boolean helpers = true;
	/** Brings missing materials from the chests around where the job began. */
	public boolean fetch = true;

	// Tunnel
	public int tunnelLength = 100;
	public boolean ores = true;
	public boolean torches = true;

	// Lumberjack
	public int trees = 10;
	public int treeRange = 24;
	/** The server fells the whole tree when its lowest log is cut, as tree feller plugins do. Off cuts every log. */
	public boolean treePlugin = false;

	// Farm
	public int farmRange = 32;
	public boolean keepFarming = false;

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

	public boolean isOn(String server) {
		return servers.getOrDefault(server, !isStrict(server));
	}

	static Config load() {
		if (Files.exists(FILE)) {
			try {
				Config config = GSON.fromJson(Files.readString(FILE), Config.class);
				if (config != null) return config.checked();
			} catch (IOException | JsonParseException e) {
				GrindWorker.LOGGER.warn("Could not read {}, using the defaults", FILE, e);
			}
		}
		return new Config();
	}

	private Config checked() {
		if (servers == null) servers = new TreeMap<>();
		if (friends == null) friends = new TreeSet<>();
		minHealth = Math.clamp(minHealth, 1, 20);
		playerRange = Math.clamp(playerRange, 4, 256);
		spareTool = Math.clamp(spareTool, 1, 500);
		clicksPerSecond = Math.clamp(clicksPerSecond, 5, 200);
		blocksPerSecond = Math.clamp(blocksPerSecond, 1, 10);
		tunnelLength = Math.clamp(tunnelLength, 1, 10_000);
		trees = Math.clamp(trees, 1, 1000);
		treeRange = Math.clamp(treeRange, 4, 64);
		farmRange = Math.clamp(farmRange, 4, 64);
		return this;
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			GrindWorker.LOGGER.warn("Could not save {}", FILE, e);
		}
	}
}
