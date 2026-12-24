package testtools;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Makes Litematica schematics for tests. Litematica is no dependency, so it is only reached by name. */
public final class Schematic {
	private static final String LITEMATICA = "fi.dy.masa.litematica.";

	private Schematic() {}

	public static boolean available() {
		return FabricLoader.getInstance().isModLoaded("litematica");
	}

	/** Copies a box of the world and places the copy somewhere else, as a player would in Litematica's menu. Call on the client. */
	public static void copy(Level world, BlockPos from, BlockPos to, BlockPos origin, String name) {
		try {
			Object area = create("selection.AreaSelection");
			call(area, "setName", name);
			call(area, "addSubRegionBox", create("selection.Box", from, to, name), true);
			call(area, "setExplicitOrigin", from);
			Object info = create("schematic.LitematicaSchematic$SchematicSaveInfo", false, false);
			Class<?> listener = Class.forName("fi.dy.masa.malilib.interfaces.IStringConsumer");
			Object silent = Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[] {listener}, (proxy, method, arguments) -> null);
			Object schematic = callStatic("schematic.LitematicaSchematic", "createFromWorld", world, area, info, "Test", silent);
			Object placement = callStatic("schematic.placement.SchematicPlacement", "createFor", schematic, origin, name, true, true);
			Object manager = manager();
			call(manager, "addSchematicPlacement", placement, false);
			call(manager, "setSelectedSchematicPlacement", placement);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	public static void removeAll() {
		try {
			Object manager = manager();
			for (Object placement : List.copyOf((Collection<?>) call(manager, "getAllSchematicsPlacements"))) call(manager, "removeSchematicPlacement", placement);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static Object manager() throws ReflectiveOperationException {
		return callStatic("data.DataManager", "getSchematicPlacementManager");
	}

	private static Object create(String type, Object... arguments) throws ReflectiveOperationException {
		for (Constructor<?> constructor : Class.forName(LITEMATICA + type).getConstructors()) if (fits(constructor.getParameterTypes(), arguments)) return constructor.newInstance(arguments);
		throw new NoSuchMethodException("new " + type);
	}

	private static Object callStatic(String type, String name, Object... arguments) throws ReflectiveOperationException {
		return invoke(Class.forName(LITEMATICA + type), null, name, arguments);
	}

	private static Object call(Object target, String name, Object... arguments) throws ReflectiveOperationException {
		return invoke(target.getClass(), target, name, arguments);
	}

	private static Object invoke(Class<?> type, Object target, String name, Object[] arguments) throws ReflectiveOperationException {
		for (Method method : type.getMethods()) {
			if (!method.getName().equals(name) || Modifier.isStatic(method.getModifiers()) != (target == null) || !fits(method.getParameterTypes(), arguments)) continue;
			try {
				return method.invoke(target, arguments);
			} catch (InvocationTargetException e) {
				throw new ReflectiveOperationException(e.getCause());
			}
		}
		throw new NoSuchMethodException(type.getName() + "." + name);
	}

	private static boolean fits(Class<?>[] types, Object[] arguments) {
		if (types.length != arguments.length) return false;
		for (int i = 0; i < types.length; i++) if (!(types[i] == boolean.class ? arguments[i] instanceof Boolean : types[i].isInstance(arguments[i]))) return false;
		return true;
	}
}
