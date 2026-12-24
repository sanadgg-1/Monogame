package kittracker.plan;

import java.util.Map;

/**
 * Something with enchantments.
 *
 * @param enchants level by enchantment id
 * @param penalty extra levels its past anvil uses add
 */
public record Gear(String item, Map<String, Integer> enchants, int penalty) implements Thing {
	public static Gear clean(String item) {
		return new Gear(item, Map.of(), 0);
	}

	/** Has at least everything wanted. */
	public boolean covers(Gear wanted) {
		return item.equals(wanted.item) && missing(wanted) == 0;
	}

	/** How many of the wanted enchantments still have to be added. */
	int missing(Gear wanted) {
		return (int) wanted.enchants.entrySet().stream().filter(enchant -> enchants.getOrDefault(enchant.getKey(), 0) < enchant.getValue()).count();
	}

	/** Nothing on it that the wanted gear does not have. */
	boolean fits(Gear wanted) {
		return enchants.keySet().stream().allMatch(wanted.enchants::containsKey);
	}
}
