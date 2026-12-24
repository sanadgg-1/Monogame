package kittracker;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.ItemStack;

/**
 * Turns the selected placement of Litematica into a kit: everything it still takes to finish it. Litematica may be
 * missing or a different version, so it is only reached by name.
 */
public final class Schematics {
	private static final String LITEMATICA = "fi.dy.masa.litematica.";
	/** Litematica waits until every chunk of the schematic is loaded. */
	private static final int COUNT_TIMEOUT = 20 * 60;

	private final Tracker tracker;
	/** Litematica's list for a placement. It fills up a moment after it was made. */
	private Object counting;
	private String kitName;
	private int waited;

	Schematics(Tracker tracker) {
		this.tracker = tracker;
	}

	public static boolean available() {
		return FabricLoader.getInstance().isModLoaded("litematica");
	}

	/**
	 * Makes a kit of the selected placement, or updates the one with its name.
	 *
	 * @return what went wrong, or null
	 */
	public String makeKit() {
		try {
			Object manager = call(type("data.DataManager"), null, "getSchematicPlacementManager");
			Object placement = call(manager.getClass(), manager, "getSelectedSchematicPlacement");
			if (placement == null) {
				List<?> all = (List<?>) call(manager.getClass(), manager, "getAllSchematicsPlacements");
				if (all.size() != 1) return all.isEmpty() ? "Load a schematic in Litematica first." : "Select one of your placements in Litematica first.";
				placement = all.getFirst();
			}
			Object schematic = call(placement.getClass(), placement, "getSchematic");
			kitName = (String) call(placement.getClass(), placement, "getName");
			// Everything at first. What is already built comes off as soon as Litematica has counted it.
			if (!fill((List<?>) call(type("materials.MaterialListUtils"), null, "createMaterialListFor", schematic), "getCountTotal")) return "That schematic is empty.";
			counting = type("materials.MaterialListPlacement").getConstructor(placement.getClass(), boolean.class).newInstance(placement, true);
			waited = 0;
			return null;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			KitTracker.LOGGER.warn("Could not read Litematica's schematic", e);
			counting = null;
			return "This version of Litematica works differently. Nothing was changed.";
		}
	}

	void tick() {
		if (counting == null) return;
		if (tracker.storage() == null || ++waited > COUNT_TIMEOUT) {
			counting = null;
			return;
		}
		try {
			List<?> list = (List<?>) call(counting.getClass(), counting, "getMaterialsAll");
			if (list.isEmpty()) return;
			counting = null;
			fill(list, "getCountMissing");
		} catch (ReflectiveOperationException | RuntimeException e) {
			KitTracker.LOGGER.warn("Could not count what is already built", e);
			counting = null;
		}
	}

	/** Whether it is still finding out what is already built. */
	public boolean isCounting() {
		return counting != null;
	}

	private boolean fill(List<?> entries, String count) throws ReflectiveOperationException {
		Kit list = new Kit(kitName);
		for (Object entry : entries) {
			ItemStack stack = (ItemStack) call(entry.getClass(), entry, "getStack");
			int amount = (Integer) call(entry.getClass(), entry, count);
			if (!stack.isEmpty() && amount > 0) list.add(new ItemStack(stack.getItem()), amount);
		}
		if (entries.isEmpty()) return false;
		Settings settings = tracker.settings();
		int index = 0;
		while (index < settings.kits.size() && !settings.kits.get(index).name.equals(kitName)) index++;
		if (index == settings.kits.size()) settings.kits.add(list);
		else settings.kits.set(index, list);
		settings.current = index;
		tracker.changed();
		return true;
	}

	private static Class<?> type(String name) throws ClassNotFoundException {
		return Class.forName(LITEMATICA + name);
	}

	private static Object call(Class<?> type, Object target, String name, Object... arguments) throws ReflectiveOperationException {
		for (Method method : type.getMethods()) {
			if (!method.getName().equals(name) || method.getParameterCount() != arguments.length || Modifier.isStatic(method.getModifiers()) != (target == null)) continue;
			try {
				return method.invoke(target, arguments);
			} catch (InvocationTargetException e) {
				throw new ReflectiveOperationException(e.getCause());
			}
		}
		throw new NoSuchMethodException(type.getName() + "." + name);
	}
}
