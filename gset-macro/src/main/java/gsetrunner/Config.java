package gsetrunner;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;

/** The places of every server and what the player chose, saved in config/gsetrunner.json. */
public final class Config {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("gsetrunner.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** @param yaw where the player looked, as for an XP farm */
	public record Place(int x, int y, int z, float yaw, float pitch) {
		public BlockPos pos() {
			return new BlockPos(x, y, z);
		}
	}

	/** What the key starts. */
	public enum Macro {
		/** Makes emeralds out of emeralds with glass panes until somebody stops it. */
		EMERALDS("Emeralds"),
		/** Makes the kits with the emeralds that are there. */
		GSETS("Gsets"),
		/** Gets the emeralds for the kits and makes the kits. */
		BOTH("Both");

		final String title;

		Macro(String title) {
			this.title = title;
		}
	}

	public Macro macro = Macro.BOTH;
	/** Whether {@link Macro#BOTH} gets its emeralds with glass panes, and not with wood. */
	public boolean panes = true;
	/** Whether the panes are thrown on the ground, so that the bag can hold everything else. */
	public boolean dropPanes = true;
	/** Whether the emeralds that glass panes bring are stored as blocks. */
	public boolean packEmeralds = true;
	/** Writes down everything a run does, for when something goes wrong. */
	public boolean log = true;
	/** By server and dimension. */
	public Map<String, Map<Spot, Place>> places = new TreeMap<>();
	/** Gear for the kits that was in the bag when the last run ended, by server and dimension. Everything else there is the player's. */
	public Map<String, List<String>> kitGear = new TreeMap<>();
	/** Waits for villagers to restock and trees to grow when nothing else is left to do. */
	public boolean waits = true;
	/** Goes to the XP farm and the anvil with what is ready before it waits. Otherwise only at the very end. */
	public boolean xpBeforeWaiting = false;
	/** Whether the player opens every villager once, instead of the macro. */
	public boolean indexByHand = false;
	/** Shows what the macro does at the top right. */
	public boolean panel = true;
	/** How far from the middle of the hall a villager may be. */
	public int hallRange = 32;

	/** Whether glass panes are traded, for emeralds or only for XP. */
	boolean usesPanes() {
		return macro != Macro.BOTH || panes;
	}

	public Map<Spot, Place> placesAt(String world) {
		return places.computeIfAbsent(world, any -> new EnumMap<>(Spot.class));
	}

	static Config load() {
		if (Files.exists(FILE)) {
			try {
				Config config = GSON.fromJson(Files.readString(FILE), Config.class);
				if (config != null) return config.checked();
			} catch (IOException | JsonParseException e) {
				GsetRunner.LOGGER.warn("Could not read {}, using the defaults", FILE, e);
			}
		}
		return new Config();
	}

	private Config checked() {
		if (macro == null) macro = Macro.BOTH;
		if (places == null) places = new TreeMap<>();
		if (kitGear == null) kitGear = new TreeMap<>();
		kitGear.values().removeIf(there -> there == null);
		places.values().removeIf(there -> there == null);
		// Names that are not known, such as from a newer version.
		places.values().forEach(there -> there.entrySet().removeIf(place -> place.getKey() == null || place.getValue() == null));
		hallRange = Math.clamp(hallRange, 4, 64);
		return this;
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			GsetRunner.LOGGER.warn("Could not save {}", FILE, e);
		}
	}
}
