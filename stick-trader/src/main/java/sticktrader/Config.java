package sticktrader;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Settings saved in config/sticktrader.json. Re-read every time the mod is switched on. */
final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("sticktrader.json");

	boolean enabled = true;
	/** Only turn logs into sticks this close to a fletcher, in blocks. 0 means anywhere. */
	int convertRange = 16;
	/** Stop after this many stick trades per fletcher per restock. 0 means sell out. 8 of 16 keeps the price at 32. */
	int maxTradesPerRestock = 0;
	/** Skip fletchers asking for more sticks than this. */
	int maxSticksPerEmerald = 64;
	/** How fast the mod may click. Paper kicks players who send too many packets. */
	int packetsPerSecond = 25;

	static Config load() {
		Config config = new Config();
		if (Files.exists(FILE)) {
			try {
				Config saved = GSON.fromJson(Files.readString(FILE), Config.class);
				if (saved != null) config = saved;
			} catch (IOException | JsonParseException e) {
				StickTrader.LOGGER.warn("Could not read {}, using the defaults", FILE, e);
				return config;
			}
		}
		config.save();
		return config;
	}

	void save() {
		try {
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			StickTrader.LOGGER.warn("Could not save {}", FILE, e);
		}
	}
}
