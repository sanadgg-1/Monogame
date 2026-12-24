package grindworker;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** What Litematica wants built. It may be missing or a different version, so it is only reached by name. */
final class Litematica {
	private static final String LITEMATICA = "fi.dy.masa.litematica.";

	/** The corners of one part of a schematic. */
	record Box(BlockPos from, BlockPos to) {}

	private final Level schematic;
	private final Object layers;
	private final Method inLayers;
	final String name;
	final List<Box> boxes;

	private Litematica(Level schematic, Object layers, Method inLayers, String name, List<Box> boxes) {
		this.schematic = schematic;
		this.layers = layers;
		this.inLayers = inLayers;
		this.name = name;
		this.boxes = boxes;
	}

	static boolean available() {
		return FabricLoader.getInstance().isModLoaded("litematica");
	}

	/** The world that only holds the schematics. */
	Level world() {
		return schematic;
	}

	/** Whether the player has this layer on screen. */
	boolean isShown(BlockPos pos) {
		try {
			return (Boolean) inLayers.invoke(layers, pos);
		} catch (ReflectiveOperationException e) {
			return true;
		}
	}

	/** The selected placement, or the only one. @throws IllegalStateException with what the player should do */
	static Litematica selected() {
		try {
			Object manager = call(type("data.DataManager"), null, "getSchematicPlacementManager");
			Object placement = call(manager.getClass(), manager, "getSelectedSchematicPlacement");
			if (placement == null) {
				List<?> all = (List<?>) call(manager.getClass(), manager, "getAllSchematicsPlacements");
				if (all.size() != 1) throw new IllegalStateException(all.isEmpty() ? "load a schematic in Litematica and place it first" : "select one of your placements in Litematica first");
				placement = all.getFirst();
			}
			Level world = (Level) call(type("world.SchematicWorldHandler"), null, "getSchematicWorld");
			if (world == null) throw new IllegalStateException("Litematica has not loaded the schematic yet");
			Class<?> required = type("schematic.placement.SubRegionPlacement$RequiredEnabled");
			Object enabled = Enum.valueOf(required.asSubclass(Enum.class), "PLACEMENT_ENABLED");
			Collection<?> parts = ((Map<?, ?>) call(placement.getClass(), placement, "getSubRegionBoxes", enabled)).values();
			List<Box> boxes = new ArrayList<>();
			for (Object part : parts) {
				BlockPos one = (BlockPos) call(part.getClass(), part, "getPos1");
				BlockPos two = (BlockPos) call(part.getClass(), part, "getPos2");
				if (one != null && two != null) boxes.add(new Box(BlockPos.min(one, two), BlockPos.max(one, two)));
			}
			if (boxes.isEmpty()) throw new IllegalStateException("that placement is switched off in Litematica");
			Object layers = call(type("data.DataManager"), null, "getRenderLayerRange");
			Method inLayers = layers.getClass().getMethod("isPositionWithinRange", BlockPos.class);
			return new Litematica(world, layers, inLayers, (String) call(placement.getClass(), placement, "getName"), boxes);
		} catch (ReflectiveOperationException | ClassCastException | LinkageError | IllegalArgumentException e) {
			GrindWorker.LOGGER.warn("Could not read Litematica's placement", e);
			throw new IllegalStateException("this version of Litematica works differently", e);
		}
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
