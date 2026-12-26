package kittracker;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.HolderLookup;

/** Kits and choices, shared between all servers. */
public final class Settings {
	private static final Path FILE = SaveFiles.FOLDER.resolve("kits.json");

	public final List<Kit> kits = new ArrayList<>();
	/** Which kit is shown. */
	public int current;
	/** Plan with the prices of cured villagers. */
	public boolean cured = true;
	/** Plan only with trades that known villagers really offer, at their price. */
	public boolean realTrades;
	/** Remember containers the first time they are opened. */
	public boolean rememberNew = true;
	/** Count what the player carries. Worn armor never counts. */
	public boolean countInventory = true;
	/** Show progress and the next steps while playing. */
	public boolean pinned;
	/** Show what villagers trade above their heads. */
	public boolean labels = true;
	/** Alt and a click lock an item in the bag. */
	public boolean locks = true;
	/** Method ids the player picked, by item. */
	public final Map<String, String> methods = new HashMap<>();

	public Kit kit() {
		return kits.get(current);
	}

	static Settings load(HolderLookup.Provider registries) {
		Settings settings = new Settings();
		JsonObject json = SaveFiles.read(FILE);
		if (json != null) {
			try {
				for (JsonElement kit : json.getAsJsonArray("kits")) settings.kits.add(Kit.load(kit.getAsJsonObject(), registries));
				settings.current = json.get("current").getAsInt();
				settings.cured = json.get("cured").getAsBoolean();
				settings.rememberNew = json.get("rememberNew").getAsBoolean();
				settings.countInventory = json.get("countInventory").getAsBoolean();
				settings.pinned = json.get("pinned").getAsBoolean();
				if (json.has("realTrades")) settings.realTrades = json.get("realTrades").getAsBoolean();
				if (json.has("labels")) settings.labels = json.get("labels").getAsBoolean();
				if (json.has("locks")) settings.locks = json.get("locks").getAsBoolean();
				json.getAsJsonObject("methods").entrySet().forEach(entry -> settings.methods.put(entry.getKey(), entry.getValue().getAsString()));
			} catch (RuntimeException e) {
				KitTracker.LOGGER.warn("Some of {} could not be read", FILE, e);
			}
		}
		if (settings.kits.isEmpty()) settings.kits.add(new Kit("My kit"));
		settings.current = Math.clamp(settings.current, 0, settings.kits.size() - 1);
		return settings;
	}

	void save(HolderLookup.Provider registries) {
		JsonObject json = new JsonObject();
		JsonArray savedKits = new JsonArray();
		kits.forEach(kit -> savedKits.add(kit.save(registries)));
		json.add("kits", savedKits);
		json.addProperty("current", current);
		json.addProperty("cured", cured);
		json.addProperty("realTrades", realTrades);
		json.addProperty("rememberNew", rememberNew);
		json.addProperty("countInventory", countInventory);
		json.addProperty("pinned", pinned);
		json.addProperty("labels", labels);
		json.addProperty("locks", locks);
		JsonObject picked = new JsonObject();
		methods.forEach(picked::addProperty);
		json.add("methods", picked);
		SaveFiles.write(FILE, json);
	}
}
