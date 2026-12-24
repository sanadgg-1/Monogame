package grindbrain.link;

import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;

/** The other mods, as far as they are installed. Their classes are only touched if they are. */
public final class Links {
	/** Grind Worker, or null. */
	public final Jobs jobs;
	/** Kit Tracker, or null. */
	public final Kits kits;

	public Links() {
		jobs = FabricLoader.getInstance().isModLoaded("grindworker") ? new WorkerLink() : null;
		kits = FabricLoader.getInstance().isModLoaded("kittracker") ? new TrackerLink() : null;
	}

	/** Whether Sanadian HUD keeps waypoints. */
	public boolean hasPlaces() {
		return FabricLoader.getInstance().getObjectShare().get("sanadianhud:places") != null;
	}

	/** Waypoints of Sanadian HUD in this dimension, by name. */
	@SuppressWarnings("unchecked")
	public Map<String, BlockPos> places() {
		return FabricLoader.getInstance().getObjectShare().get("sanadianhud:places") instanceof Supplier<?> places ? (Map<String, BlockPos>) places.get() : Map.of();
	}

	/** @param name may be empty */
	@SuppressWarnings("unchecked")
	public boolean savePlace(String name) {
		if (!(FabricLoader.getInstance().getObjectShare().get("sanadianhud:save_place") instanceof Consumer<?> save)) return false;
		((Consumer<String>) save).accept(name);
		return true;
	}
}
