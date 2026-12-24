package kitautopilot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** What is switched on, saved in config/kitautopilot.json. */
final class Config {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("kitautopilot.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	boolean buyer = true;
	boolean workshop = true;
	boolean packer = true;
	boolean brewer = true;
	boolean roller = true;
	/** Trades that cost more emeralds per item are left alone. */
	int maxPrice = 40;
	/** Book to roll for, such as {@code minecraft:enchanted_book{minecraft:mending/1}}, or empty for any the plan needs. */
	String rollFor = "";
	int maxRollPrice = 30;
	int packetsPerSecond = 25;

	static Config load() {
		if (Files.exists(FILE)) {
			try {
				Config config = GSON.fromJson(Files.readString(FILE), Config.class);
				if (config != null) {
					config.packetsPerSecond = Math.clamp(config.packetsPerSecond, 5, 200);
					if (config.rollFor == null) config.rollFor = "";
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
