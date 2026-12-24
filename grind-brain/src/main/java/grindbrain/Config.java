package grindbrain;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** What the player chose, saved in config/grindbrain.json. The key has a file of its own. */
public final class Config {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("grindbrain.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Whether what is not understood here may go to Claude. It also needs a key. */
	public boolean askClaude = true;
	/** The id of the model, or empty for the newest Opus. */
	public String model = "";
	/** How long Claude thinks: low, medium or high. */
	public String effort = "medium";

	static Config load() {
		if (Files.exists(FILE)) {
			try {
				Config config = GSON.fromJson(Files.readString(FILE), Config.class);
				if (config != null) return config.checked();
			} catch (IOException | JsonParseException e) {
				GrindBrain.LOGGER.warn("Could not read {}, using the defaults", FILE, e);
			}
		}
		return new Config();
	}

	private Config checked() {
		if (model == null) model = "";
		if (effort == null || !effort.matches("low|medium|high")) effort = "medium";
		return this;
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			GrindBrain.LOGGER.warn("Could not save {}", FILE, e);
		}
	}
}
