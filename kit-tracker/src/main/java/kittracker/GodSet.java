package kittracker;

import java.util.List;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** Maxed armor and tools with enchantments that librarians sell. */
public final class GodSet {
	private static final Map<String, List<String>> PIECES = Map.of(
			"helmet", List.of("protection", "unbreaking", "mending", "respiration", "aqua_affinity"),
			"chestplate", List.of("protection", "unbreaking", "mending"),
			"leggings", List.of("protection", "unbreaking", "mending"),
			"boots", List.of("protection", "unbreaking", "mending", "feather_falling", "depth_strider"),
			"sword", List.of("sharpness", "unbreaking", "mending", "fire_aspect", "looting", "sweeping_edge"),
			"pickaxe", List.of("efficiency", "unbreaking", "mending", "fortune"),
			"axe", List.of("sharpness", "efficiency", "unbreaking", "mending"),
			"shovel", List.of("efficiency", "unbreaking", "mending"));
	private static final List<String> ORDER = List.of("helmet", "chestplate", "leggings", "boots", "sword", "pickaxe", "axe", "shovel");

	private GodSet() {}

	/** @param material "diamond" or "netherite" */
	public static List<ItemStack> pieces(String material, RegistryAccess registries) {
		Registry<Enchantment> enchantments = registries.lookupOrThrow(Registries.ENCHANTMENT);
		return ORDER.stream().map(piece -> {
			ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(material + "_" + piece)));
			for (String name : PIECES.get(piece)) {
				enchantments.get(Identifier.withDefaultNamespace(name)).ifPresent(enchantment -> stack.enchant(enchantment, enchantment.value().getMaxLevel()));
			}
			return stack;
		}).toList();
	}
}
