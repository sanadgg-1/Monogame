package gsetrunner;

import grindworker.Hands;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import kittracker.Things;
import kittracker.plan.Gear;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * What belongs to the player and not to the kit: used, enchanted and named gear that was in the bag at the start, the
 * axe for the trees, and locked slots. None of it goes into a chest, counts for the plan or gets onto the anvil.
 */
final class Own {
	/** One piece, which wears down and gets mended. Others that are made later can look just the same. */
	private static final class Piece {
		final String kind;
		final String name;
		int damage;
		/** Not in the bag any more. It may have broken, and one like it that turns up later is a new one. */
		boolean gone;

		Piece(ItemStack stack) {
			kind = kind(stack);
			name = stack.getHoverName().getString();
			damage = stack.getDamageValue();
		}
	}

	private final List<Piece> pieces = new ArrayList<>();

	/**
	 * @param kitGear what {@link #kitGear()} said when the last run ended, because that was not the player's
	 * @param chops whether an axe is needed for trees
	 */
	Own(Collection<String> kitGear, boolean chops) {
		List<String> kit = new ArrayList<>(kitGear);
		List<ItemStack> rest = new ArrayList<>();
		for (ItemStack stack : bag()) {
			if (!isGear(stack) || kit.remove(describe(stack))) continue;
			if (stack.isDamaged() || stack.isEnchanted() || stack.has(DataComponents.CUSTOM_NAME)) pieces.add(new Piece(stack));
			else rest.add(stack);
		}
		// Chopping wears it down, so it is no good for the kit.
		if (chops && bag().stream().noneMatch(stack -> stack.is(ItemTags.AXES) && has(stack))) {
			rest.stream().filter(stack -> stack.is(ItemTags.AXES)).max((a, b) -> Integer.compare(a.getMaxDamage(), b.getMaxDamage())).ifPresent(axe -> pieces.add(new Piece(axe)));
		}
	}

	private static List<ItemStack> bag() {
		Inventory bag = Minecraft.getInstance().player.getInventory();
		List<ItemStack> stacks = new ArrayList<>(bag.getNonEquipmentItems());
		stacks.add(Minecraft.getInstance().player.getOffhandItem());
		return stacks;
	}

	/** Tools, weapons and armor. */
	static boolean isGear(ItemStack stack) {
		return stack.isDamageableItem() && Things.of(stack) instanceof Gear gear && !gear.isBook();
	}

	/** The item with its enchantments. */
	private static String kind(ItemStack stack) {
		Map<String, Integer> enchants = new TreeMap<>(Things.enchants(stack));
		return BuiltInRegistries.ITEM.getKey(stack.getItem()) + enchants.entrySet().stream().map(enchant -> " " + enchant.getKey() + "/" + enchant.getValue()).collect(Collectors.joining());
	}

	private static String describe(ItemStack stack) {
		return kind(stack) + " #" + stack.getDamageValue();
	}

	/** Whether this very stack in the bag is the player's. */
	boolean has(ItemStack stack) {
		if (stack.isEmpty()) return false;
		Inventory bag = Minecraft.getInstance().player.getInventory();
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) if (bag.getItem(i) == stack && Hands.isLocked(i)) return true;
		return isGear(stack) && stacks().stream().anyMatch(own -> own == stack);
	}

	/** Where each piece is now. */
	private List<ItemStack> stacks() {
		List<ItemStack> left = new ArrayList<>(bag());
		List<ItemStack> found = new ArrayList<>();
		for (Piece piece : pieces) {
			ItemStack best = find(piece, left);
			if (best == null) continue;
			left.removeIf(stack -> stack == best);
			found.add(best);
		}
		return found;
	}

	/** The one that is about as worn as it was a moment ago. */
	private static ItemStack find(Piece piece, List<ItemStack> among) {
		ItemStack best = null;
		for (ItemStack stack : among) {
			if (!isGear(stack) || !stack.getHoverName().getString().equals(piece.name) || !kind(stack).equals(piece.kind)) continue;
			if (piece.gone && stack.getDamageValue() != piece.damage) continue;
			if (best == null || Math.abs(stack.getDamageValue() - piece.damage) < Math.abs(best.getDamageValue() - piece.damage)) best = stack;
		}
		return best;
	}

	/** Call every tick, to keep up with the wear. */
	void update() {
		List<ItemStack> left = new ArrayList<>(bag());
		for (Piece piece : pieces) {
			ItemStack stack = find(piece, left);
			piece.gone = stack == null;
			if (stack == null) continue;
			piece.damage = stack.getDamageValue();
			left.removeIf(any -> any == stack);
		}
	}

	/** Gear in the bag that is for the kit. The next run has to know, or it would take it for the player's. */
	List<String> kitGear() {
		return bag().stream().filter(stack -> isGear(stack) && !has(stack)).map(Own::describe).sorted().toList();
	}

	/** Names of what the player might have meant for the kit. */
	List<String> alike(Collection<String> items) {
		return stacks().stream().filter(stack -> items.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())).map(stack -> stack.getHoverName().getString()).distinct().toList();
	}
}
