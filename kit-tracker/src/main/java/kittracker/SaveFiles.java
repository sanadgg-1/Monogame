package kittracker;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;

/** Reads and writes the mod's JSON files in config/kittracker. */
final class SaveFiles {
	static final Path FOLDER = FabricLoader.getInstance().getConfigDir().resolve("kittracker");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private SaveFiles() {}

	/** @return null if there is no such file, or it is damaged. A damaged file is kept with ".broken" added. */
	static JsonObject read(Path file) {
		if (!Files.exists(file)) return null;
		try {
			return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		} catch (IOException | JsonParseException | IllegalStateException e) {
			KitTracker.LOGGER.warn("Could not read {}", file, e);
			try {
				Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException moveFailed) {
				KitTracker.LOGGER.warn("Could not set {} aside", file, moveFailed);
			}
			return null;
		}
	}

	/** Writes to a second file first, so a crash halfway never leaves a damaged one. */
	static void write(Path file, JsonObject json) {
		try {
			Files.createDirectories(file.getParent());
			Path fresh = file.resolveSibling(file.getFileName() + ".new");
			Files.writeString(fresh, GSON.toJson(json));
			Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			KitTracker.LOGGER.warn("Could not save {}", file, e);
		}
	}

	static void delete(Path file) {
		try {
			Files.deleteIfExists(file);
		} catch (IOException e) {
			KitTracker.LOGGER.warn("Could not delete {}", file, e);
		}
	}

	static List<Path> list(Path folder) {
		if (!Files.isDirectory(folder)) return List.of();
		try (Stream<Path> files = Files.list(folder)) {
			return files.filter(file -> file.toString().endsWith(".json")).toList();
		} catch (IOException e) {
			KitTracker.LOGGER.warn("Could not list {}", folder, e);
			return List.of();
		}
	}

	static JsonElement encode(ItemStack stack, HolderLookup.Provider registries) {
		return ItemStack.CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, registries), stack)
				.resultOrPartial(error -> KitTracker.LOGGER.warn("Could not save {}: {}", stack, error)).orElse(null);
	}

	static ItemStack decode(JsonElement json, HolderLookup.Provider registries) {
		return ItemStack.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, registries), json)
				.resultOrPartial(error -> KitTracker.LOGGER.warn("Skipped an item this version does not know: {}", error)).orElse(ItemStack.EMPTY);
	}

	static JsonArray encodeAll(List<ItemStack> stacks, HolderLookup.Provider registries) {
		JsonArray array = new JsonArray();
		for (ItemStack stack : stacks) {
			JsonElement json = encode(stack, registries);
			if (json != null) array.add(json);
		}
		return array;
	}
}
