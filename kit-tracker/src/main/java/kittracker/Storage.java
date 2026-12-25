package kittracker;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import kittracker.plan.Stock;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;

/** Every remembered container on one server or in one world. Each has its own file, so saving stays quick. */
public final class Storage {
	private final Path folder;
	private final HolderLookup.Provider registries;
	private final Map<String, Place> places = new LinkedHashMap<>();
	private Stock counted;
	/** Goes up with every change. */
	private int version;

	/** @param server a name for the server or world, safe as a folder name */
	Storage(String server, HolderLookup.Provider registries) {
		this.folder = SaveFiles.FOLDER.resolve("storage").resolve(server);
		this.registries = registries;
		for (Path file : SaveFiles.list(folder)) {
			JsonObject json = SaveFiles.read(file);
			if (json == null) continue;
			try {
				Place place = Place.load(json, registries);
				places.put(place.id(), place);
			} catch (RuntimeException e) {
				KitTracker.LOGGER.warn("Skipped {}, which is not a saved container", file, e);
			}
		}
	}

	public Collection<Place> places() {
		return places.values();
	}

	public Place get(String id) {
		return places.get(id);
	}

	int version() {
		return version;
	}

	/** Remembers what is in a container. Empty ones are only kept if the player named them. */
	void update(Place opened, List<ItemStack> items) {
		Place known = places.get(opened.id());
		if (known != null) {
			opened.name = known.name;
			opened.counted = known.counted;
		}
		opened.setItems(items);
		opened.seen = System.currentTimeMillis();
		if (items.isEmpty() && opened.name.isBlank()) {
			if (known != null) forget(known);
			return;
		}
		places.put(opened.id(), opened);
		changed(opened);
	}

	/** Counts what is in an open container right now, so that nothing counts twice while it moves to the bag. It is saved once the container closes. */
	void peek(Place opened, List<ItemStack> items) {
		Place known = places.get(opened.id());
		if (known == null) {
			if (items.isEmpty()) return;
			places.put(opened.id(), opened);
			known = opened;
		} else if (isSame(known.items(), items)) {
			return;
		}
		known.setItems(items);
		counted = null;
		version++;
	}

	private static boolean isSame(List<ItemStack> one, List<ItemStack> other) {
		if (one.size() != other.size()) return false;
		for (int i = 0; i < one.size(); i++) if (!ItemStack.matches(one.get(i), other.get(i))) return false;
		return true;
	}

	/** Saves a place after its name or settings changed. */
	public void changed(Place place) {
		SaveFiles.write(file(place), place.save(registries));
		counted = null;
		version++;
	}

	public void forget(Place place) {
		places.remove(place.id());
		SaveFiles.delete(file(place));
		counted = null;
		version++;
	}

	private Path file(Place place) {
		return folder.resolve(place.id() + ".json");
	}

	/** Everything in the places that count. */
	Stock stock() {
		if (counted == null) {
			counted = new Stock();
			places.values().stream().filter(place -> place.counted).forEach(place -> counted.addAll(place.stock()));
		}
		return counted;
	}

	Stream<Things.Box> countedBoxes() {
		return places.values().stream().filter(place -> place.counted).flatMap(place -> place.boxes().stream());
	}
}
