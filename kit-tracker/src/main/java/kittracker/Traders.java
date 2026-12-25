package kittracker;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;

/** Every villager the player has traded with on one server or in one world. Each has its own file. */
public final class Traders {
	private final Path folder;
	private final HolderLookup.Provider registries;
	private final Map<UUID, Trader> traders = new LinkedHashMap<>();
	/** Goes up with every change. */
	private int version;

	/** @param server a name for the server or world, safe as a folder name */
	Traders(String server, HolderLookup.Provider registries) {
		this.folder = SaveFiles.FOLDER.resolve("villagers").resolve(server);
		this.registries = registries;
		Trader.endless = false;
		for (Path file : SaveFiles.list(folder)) {
			JsonObject json = SaveFiles.read(file);
			if (json == null) continue;
			try {
				Trader trader = Trader.load(json, registries);
				traders.put(trader.id, trader);
			} catch (RuntimeException e) {
				KitTracker.LOGGER.warn("Skipped {}, which is not a saved villager", file, e);
			}
		}
	}

	public Collection<Trader> all() {
		return traders.values();
	}

	/** Null if the player has not traded with it. */
	public Trader get(UUID id) {
		return traders.get(id);
	}

	int version() {
		return version;
	}

	/** Whether the villagers of this server were seen to restock at once, again and again. */
	public boolean isEndless() {
		return Trader.endless;
	}

	void setEndless(boolean endless) {
		if (Trader.endless == endless) return;
		KitTracker.LOGGER.info(endless ? "Villagers restock at once here" : "Villagers don't restock at once here");
		Trader.endless = endless;
		version++;
	}

	void save(Trader trader) {
		version++;
		traders.put(trader.id, trader);
		SaveFiles.write(file(trader), trader.save(registries));
	}

	public void forget(Trader trader) {
		version++;
		traders.remove(trader.id);
		SaveFiles.delete(file(trader));
	}

	private Path file(Trader trader) {
		return folder.resolve(trader.id + ".json");
	}
}
