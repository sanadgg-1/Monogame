package kittracker.plan;

import java.util.List;

/**
 * Names for things in a plan. Most are item ids. Potions, tipped arrows and enchanted books carry
 * their contents in braces: {@code minecraft:splash_potion{minecraft:strong_strength}} and
 * {@code minecraft:enchanted_book{minecraft:protection/4}}. A choice of items is a tag such as
 * {@code #minecraft:planks}, or ids joined with a bar.
 */
public final class Keys {
	public static final String XP = "xp";
	public static final String EMERALD = "minecraft:emerald";
	/** A box of any colour. */
	public static final String SHULKER_BOX = "#minecraft:shulker_boxes";
	public static final String WATER_BOTTLE = potion("minecraft:potion", "minecraft:water");

	private Keys() {}

	public static String potion(String item, String potion) {
		return item + "{" + potion + "}";
	}

	public static String book(String enchantment, int level) {
		return "minecraft:enchanted_book{" + enchantment + "/" + level + "}";
	}

	/** The item id without any contents. */
	public static String item(String key) {
		int brace = key.indexOf('{');
		return brace < 0 ? key : key.substring(0, brace);
	}

	/** What is inside the braces, or an empty string. */
	public static String contents(String key) {
		int brace = key.indexOf('{');
		return brace < 0 ? "" : key.substring(brace + 1, key.length() - 1);
	}

	public static boolean isChoice(String key) {
		return key.startsWith("#") || key.contains("|");
	}

	public static List<String> split(String key) {
		return List.of(key.split("\\|"));
	}
}
