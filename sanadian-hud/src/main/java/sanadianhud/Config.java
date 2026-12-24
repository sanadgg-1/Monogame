package sanadianhud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Keeps every group in config/sanadianhud.json. */
final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("sanadianhud.json");

	private Config() {}

	/** Whether the mod runs for the first time. */
	static boolean isNew() {
		return !Files.exists(FILE);
	}

	static void load(List<? extends Group> groups) {
		if (isNew()) return;
		try {
			JsonObject saved = GSON.fromJson(Files.readString(FILE), JsonObject.class);
			if (saved == null) return;
			for (Group group : groups) if (saved.get(group.id) instanceof JsonObject own) group.load(own);
		} catch (IOException | RuntimeException e) {
			SanadianHud.LOGGER.warn("Could not read {}, so the standard settings are used", FILE, e);
		}
	}

	static void save(List<? extends Group> groups) {
		JsonObject saved = new JsonObject();
		for (Group group : groups) {
			JsonObject own = new JsonObject();
			group.save(own);
			saved.add(group.id, own);
		}
		try {
			Files.createDirectories(FILE.getParent());
			Path unfinished = FILE.resolveSibling("sanadianhud.json.new");
			Files.writeString(unfinished, GSON.toJson(saved));
			Files.move(unfinished, FILE, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			SanadianHud.LOGGER.error("Could not save {}", FILE, e);
		}
	}
}
