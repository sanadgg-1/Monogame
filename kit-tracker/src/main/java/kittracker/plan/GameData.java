package kittracker.plan;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;

/**
 * Recipes, trades and tags read from the game's own files. Servers no longer send recipes to the
 * client, and reading them here means they always match the installed version.
 */
public final class GameData {
	final Map<String, JsonObject> recipes;
	final Map<String, JsonObject> trades;
	final Map<String, JsonObject> enchantments;
	private final Map<String, JsonObject> itemTags;
	private final Map<String, JsonObject> enchantmentTags;

	private GameData(PackResources pack) {
		recipes = read(pack, "recipe");
		trades = read(pack, "villager_trade");
		enchantments = read(pack, "enchantment");
		itemTags = read(pack, "tags/item");
		enchantmentTags = read(pack, "tags/enchantment");
	}

	public static GameData load() {
		return new GameData(ServerPacksSource.createVanillaPackSource().fullResources());
	}

	private static Map<String, JsonObject> read(PackResources pack, String folder) {
		Map<String, JsonObject> files = new TreeMap<>();
		pack.listResources(PackType.SERVER_DATA, "minecraft", folder, (id, resource) -> {
			try (Reader reader = new InputStreamReader(resource.get(), StandardCharsets.UTF_8)) {
				String path = id.getPath();
				files.put(path.substring(folder.length() + 1, path.length() - ".json".length()), JsonParser.parseReader(reader).getAsJsonObject());
			} catch (IOException e) {
				throw new IllegalStateException("Could not read " + id, e);
			}
		});
		return files;
	}

	/** Every item in a choice key, with nested tags opened up. */
	List<String> members(String choice) {
		Set<String> found = new LinkedHashSet<>();
		for (String part : Keys.split(choice)) addMembers(itemTags, part, found);
		return new ArrayList<>(found);
	}

	Set<String> enchantmentsIn(String tag) {
		Set<String> found = new LinkedHashSet<>();
		addMembers(enchantmentTags, tag, found);
		return found;
	}

	private static void addMembers(Map<String, JsonObject> tags, String entry, Set<String> found) {
		if (!entry.startsWith("#")) {
			found.add(entry);
			return;
		}
		JsonObject tag = tags.get(entry.substring("#minecraft:".length()));
		if (tag == null) return;
		for (JsonElement value : tag.getAsJsonArray("values")) {
			addMembers(tags, value.isJsonObject() ? value.getAsJsonObject().get("id").getAsString() : value.getAsString(), found);
		}
	}

	/** An ingredient is an item, a tag, or a list of either. */
	static String ingredient(JsonElement json) {
		if (json.isJsonArray()) {
			JsonArray options = json.getAsJsonArray();
			List<String> parts = new ArrayList<>();
			options.forEach(option -> parts.add(ingredient(option)));
			return String.join("|", parts);
		}
		return json.getAsString();
	}
}
