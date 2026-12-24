package kittracker;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import kittracker.plan.Gear;
import kittracker.plan.Keys;
import kittracker.plan.Stock;
import kittracker.plan.Thing;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/** Translates between items in the game and the names the planner uses. */
public final class Things {
	private Things() {}

	public record Box(Thing box, Stock contents) {}

	/** What an item counts as. Names, trims and dyes make no difference. */
	public static Thing of(ItemStack stack) {
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		Map<String, Integer> enchants = enchants(stack);
		if (stack.is(Items.ENCHANTED_BOOK) && enchants.size() <= 1) return new Thing.Plain(Keys.book(enchants));
		if (!enchants.isEmpty() || stack.isDamageableItem()) return new Gear(id, enchants, stack.getOrDefault(DataComponents.REPAIR_COST, 0));

		PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
		if (potion != null && potion.potion().isPresent()) return new Thing.Plain(Keys.potion(id, potion.potion().get().getRegisteredName()));
		Fireworks fireworks = stack.get(DataComponents.FIREWORKS);
		if (fireworks != null && fireworks.flightDuration() > 1) return new Thing.Plain(id + "{" + fireworks.flightDuration() + "}");
		return new Thing.Plain(id);
	}

	/** Enchantment levels by id, for books and gear alike. */
	public static Map<String, Integer> enchants(ItemStack stack) {
		Map<String, Integer> enchants = new TreeMap<>();
		EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet().forEach(entry -> enchants.put(entry.getKey().getRegisteredName(), entry.getIntValue()));
		return enchants;
	}

	/** What a kit asks for with this item. A shulker box of any colour will do, and past anvil use is no matter. */
	public static Thing wanted(ItemStack stack) {
		if (stack.is(ItemTags.SHULKER_BOXES)) return new Thing.Plain(Keys.SHULKER_BOX);
		return of(stack) instanceof Gear gear ? new Gear(gear.item(), gear.enchants(), 0) : of(stack);
	}

	/** Items inside a shulker box or bundle, or nothing. */
	public static Stream<ItemStack> inside(ItemStack stack) {
		BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
		if (bundle != null) return bundle.itemCopies();
		return stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream();
	}

	/** Counts items and everything inside them. A box only counts as a spare box when it is empty. */
	public static void count(Stream<ItemStack> stacks, Stock into) {
		stacks.filter(stack -> !stack.isEmpty()).forEach(stack -> {
			boolean empty = inside(stack).findAny().isEmpty();
			if (empty) into.add(of(stack), stack.getCount());
			else count(inside(stack), into);
		});
	}

	/** Every shulker box or bundle with something in it, and what that is. */
	public static List<Box> boxes(Stream<ItemStack> stacks) {
		List<Box> boxes = new ArrayList<>();
		stacks.forEach(stack -> {
			Stock contents = new Stock();
			count(inside(stack), contents);
			if (!contents.plain().isEmpty() || !contents.gear().isEmpty()) boxes.add(new Box(of(stack), contents));
		});
		return boxes;
	}

	/** An item to show for a planner key. */
	public static ItemStack icon(String key, RegistryAccess registries) {
		if (key.equals(Keys.XP)) return new ItemStack(Items.EXPERIENCE_BOTTLE);
		if (key.equals(Keys.SHULKER_BOX)) return new ItemStack(Items.SHULKER_BOX);
		if (Keys.isChoice(key)) return ItemStack.EMPTY;
		Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(Keys.item(key)));
		String contents = Keys.contents(key);
		if (contents.isEmpty()) return new ItemStack(item);
		if (item == Items.FIREWORK_ROCKET) {
			ItemStack rocket = new ItemStack(item);
			rocket.set(DataComponents.FIREWORKS, new Fireworks(Integer.parseInt(contents), List.of()));
			return rocket;
		}
		if (item == Items.ENCHANTED_BOOK) {
			ItemStack book = new ItemStack(item);
			for (String part : contents.split(",")) {
				Pair<Holder<Enchantment>, Integer> enchant = enchantment(part, registries);
				if (enchant != null) EnchantmentHelper.updateEnchantments(book, enchants -> enchants.set(enchant.getFirst(), enchant.getSecond()));
			}
			return book;
		}
		return BuiltInRegistries.POTION.get(Identifier.parse(contents)).map(potion -> PotionContents.createItemStack(item, potion)).orElseGet(() -> new ItemStack(item));
	}

	public static ItemStack icon(Gear gear, RegistryAccess registries) {
		ItemStack stack = icon(gear.item(), registries);
		gear.enchants().forEach((id, level) -> {
			Pair<Holder<Enchantment>, Integer> enchant = enchantment(id + "/" + level, registries);
			if (enchant != null) stack.enchant(enchant.getFirst(), level);
		});
		return stack;
	}

	public static String name(String key, RegistryAccess registries) {
		if (key.equals(Keys.XP)) return "XP";
		if (key.equals(Keys.SHULKER_BOX)) return "Shulker Box";
		if (Keys.isChoice(key)) {
			return Arrays.stream(key.split("\\|")).limit(2)
					.map(part -> part.startsWith("#") ? "any " + part.substring(part.indexOf(':') + 1).replace('_', ' ') : name(part, registries))
					.collect(Collectors.joining(" or "));
		}
		String contents = Keys.contents(key);
		if (Keys.item(key).equals("minecraft:enchanted_book") && !contents.isEmpty()) {
			return Arrays.stream(contents.split(",")).map(part -> enchantmentName(part, registries)).collect(Collectors.joining(" + ")) + " book";
		}
		String name = icon(key, registries).getHoverName().getString();
		if (key.startsWith("minecraft:firework_rocket{")) return name + " (flight " + contents + ")";
		// Long and strong potions have the same name in the game.
		if (contents.contains(":strong_")) return name + " II";
		if (contents.contains(":long_")) return name + " (long)";
		return name;
	}

	/** @param part an enchantment id and level, such as {@code minecraft:protection/4} */
	private static String enchantmentName(String part, RegistryAccess registries) {
		Pair<Holder<Enchantment>, Integer> enchant = enchantment(part, registries);
		return enchant == null ? part : Enchantment.getFullname(enchant.getFirst(), enchant.getSecond()).getString();
	}

	/** Replaces planner keys for books with what players call them. */
	public static String readableBooks(String text, RegistryAccess registries) {
		StringBuilder result = new StringBuilder();
		String start = "minecraft:enchanted_book{";
		int from = 0;
		for (int at = text.indexOf(start); at >= 0; at = text.indexOf(start, from)) {
			int end = text.indexOf('}', at);
			result.append(text, from, at).append(Arrays.stream(text.substring(at + start.length(), end).split(",")).map(part -> enchantmentName(part, registries)).collect(Collectors.joining(" and ")));
			from = end + 1;
		}
		return result.append(text.substring(from)).toString();
	}

	private static Pair<Holder<Enchantment>, Integer> enchantment(String part, RegistryAccess registries) {
		String[] idAndLevel = part.split("/");
		return registries.lookupOrThrow(Registries.ENCHANTMENT).get(Identifier.parse(idAndLevel[0]))
				.map(holder -> Pair.of((Holder<Enchantment>) holder, Integer.parseInt(idAndLevel[1]))).orElse(null);
	}

	/** Same items merged into one stack each, most first. */
	public static List<ItemStack> merge(Stream<ItemStack> stacks) {
		List<ItemStack> merged = new ArrayList<>();
		stacks.filter(stack -> !stack.isEmpty()).forEach(stack -> {
			for (ItemStack known : merged) {
				if (ItemStack.isSameItemSameComponents(known, stack)) {
					known.grow(stack.getCount());
					return;
				}
			}
			merged.add(stack.copy());
		});
		merged.sort(Comparator.comparingInt(stack -> -stack.getCount()));
		return merged;
	}
}
