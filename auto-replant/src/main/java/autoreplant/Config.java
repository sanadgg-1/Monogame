package autoreplant;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Settings saved in config/autoreplant.json. */
final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("autoreplant.json");

	boolean enabled = true;
	/** Uses bone meal from the inventory on new saplings until the tree stands. */
	boolean boneMeal = false;
	/** Says above the hotbar how many were planted and how many are left. */
	boolean messages = true;

	static Config load() {
		if (Files.exists(FILE)) {
			try {
				Config saved = GSON.fromJson(Files.readString(FILE), Config.class);
				if (saved != null) return saved;
			} catch (IOException | JsonParseException e) {
				AutoReplant.LOGGER.warn("Could not read {}, using the defaults", FILE, e);
			}
		}
		return new Config();
	}

	void save() {
		try {
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			AutoReplant.LOGGER.warn("Could not save {}", FILE, e);
		}
	}
}
