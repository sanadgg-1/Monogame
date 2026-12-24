package grindbrain.words;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Finds what the player means among real names, with the short names players use and small typing mistakes. */
public final class Names {
	/** What players say, and what the game calls it. The longest that fits is taken. */
	private static final List<Map.Entry<String, String>> SHORT = List.of(
			Map.entry("notch apple", "enchanted golden apple"), Map.entry("god apple", "enchanted golden apple"), Map.entry("egap", "enchanted golden apple"), Map.entry("gapple", "golden apple"), Map.entry("gap", "golden apple"),
			Map.entry("xp bottle", "bottle o' enchanting"), Map.entry("exp bottle", "bottle o' enchanting"), Map.entry("experience bottle", "bottle o' enchanting"), Map.entry("bottle of enchanting", "bottle o' enchanting"), Map.entry("xp", "bottle o' enchanting"),
			Map.entry("totem", "totem of undying"), Map.entry("pearl", "ender pearl"), Map.entry("epearl", "ender pearl"), Map.entry("rocket", "firework rocket"), Map.entry("obby", "obsidian"), Map.entry("crying obby", "crying obsidian"),
			Map.entry("crystal", "end crystal"), Map.entry("anchor", "respawn anchor"), Map.entry("web", "cobweb"), Map.entry("shulker", "shulker box"), Map.entry("shulk", "shulker box"), Map.entry("e chest", "ender chest"), Map.entry("echest", "ender chest"),
			Map.entry("debris", "ancient debris"), Map.entry("neth", "netherite"), Map.entry("dia", "diamond"), Map.entry("helm", "helmet"), Map.entry("chest plate", "chestplate"), Map.entry("legs", "leggings"), Map.entry("pants", "leggings"),
			Map.entry("pick", "pickaxe"), Map.entry("str", "strength"), Map.entry("speed", "swiftness"), Map.entry("fire res", "fire resistance"), Map.entry("regen", "regeneration"), Map.entry("heal", "healing"), Map.entry("invis", "invisibility"),
			Map.entry("pot", "potion"), Map.entry("cobble", "cobblestone"), Map.entry("glow stone", "glowstone"), Map.entry("template", "netherite upgrade"), Map.entry("lapis", "lapis lazuli"),
			Map.entry("redstone", "redstone dust"), Map.entry("slime ball", "slimeball"), Map.entry("wart", "nether wart"), Map.entry("blaze", "blaze rod"), Map.entry("prot", "protection"), Map.entry("sharp", "sharpness"), Map.entry("eff", "efficiency"), Map.entry("unb", "unbreaking"));
	private static final Set<String> EMPTY_WORDS = Set.of("of", "the", "a", "an", "my", "some", "any", "with", "o'", "and");
	private static final Map<String, String> LEVELS = Map.of("1", "i", "2", "ii", "3", "iii", "4", "iv", "5", "v");

	private Names() {}

	/**
	 * What fits best: the same name, or else every name with all of the words, or else names that are nearly spelled so.
	 *
	 * @return some of the names, or nothing
	 */
	public static Set<String> find(String wanted, Collection<String> names) {
		String said = normal(wanted);
		Set<String> found = find(words(real(said)), names);
		return found.isEmpty() ? find(words(said), names) : found;
	}

	private static Set<String> find(List<String> wanted, Collection<String> names) {
		if (wanted.isEmpty()) return Set.of();
		Set<String> same = new LinkedHashSet<>();
		Set<String> containing = new LinkedHashSet<>();
		Set<String> near = new LinkedHashSet<>();
		for (String name : names) {
			List<String> words = words(normal(name));
			if (words.equals(wanted)) same.add(name);
			if (words.containsAll(wanted)) containing.add(name);
			else if (wanted.stream().allMatch(word -> words.stream().anyMatch(other -> isNear(word, other)))) near.add(name);
		}
		if (!same.isEmpty()) return same;
		if (!containing.isEmpty()) return containing;
		// A mistake in the whole name is likelier than one in a longer name.
		Set<String> close = near.stream().filter(name -> words(normal(name)).size() == wanted.size()).collect(Collectors.toCollection(LinkedHashSet::new));
		return close.isEmpty() ? near : close;
	}

	private static String real(String said) {
		List<String> words = List.of(said.split(" "));
		StringBuilder result = new StringBuilder();
		for (int at = 0; at < words.size(); ) {
			int taken = 1;
			String real = words.get(at);
			for (Map.Entry<String, String> entry : SHORT) {
				int length = entry.getKey().split(" ").length;
				if (length < taken || at + length > words.size() || !String.join(" ", words.subList(at, at + length)).equals(entry.getKey())) continue;
				// "ender pearl" is already complete, and so is "golden apple" in "enchanted golden apple".
				if (said.contains(normal(entry.getValue()))) continue;
				taken = length;
				real = normal(entry.getValue());
			}
			result.append(result.isEmpty() ? "" : " ").append(real);
			at += taken;
		}
		return result.toString();
	}

	/** Lower case, one of a kind, and levels as in the game. */
	static String normal(String name) {
		return Arrays.stream(name.toLowerCase(Locale.ROOT).replace('\u2019', '\'').replaceAll("[()+,_]", " ").strip().split("\\s+")).map(word -> LEVELS.getOrDefault(word, single(word))).collect(Collectors.joining(" "));
	}

	private static String single(String word) {
		if (word.length() < 4 || word.endsWith("ss") || word.endsWith("us") || word.equals("leggings") || word.equals("protections")) return word;
		if (word.endsWith("ies")) return word.substring(0, word.length() - 3) + "y";
		if (word.endsWith("oes") || word.endsWith("ches") || word.endsWith("shes") || word.endsWith("xes")) return word.substring(0, word.length() - 2);
		return word.endsWith("s") ? word.substring(0, word.length() - 1) : word;
	}

	private static List<String> words(String normal) {
		return Arrays.stream(normal.split(" ")).filter(word -> !word.isEmpty() && !EMPTY_WORDS.contains(word)).toList();
	}

	private static boolean isNear(String word, String other) {
		if (word.equals(other)) return true;
		int allowed = word.length() >= 8 ? 2 : word.length() >= 4 ? 1 : 0;
		return allowed > 0 && Math.abs(word.length() - other.length()) <= allowed && distance(word, other) <= allowed;
	}

	/** Letters to change, add, take away or swap with their neighbour. */
	static int distance(String a, String b) {
		int[][] cost = new int[a.length() + 1][b.length() + 1];
		for (int i = 0; i <= a.length(); i++) cost[i][0] = i;
		for (int j = 0; j <= b.length(); j++) cost[0][j] = j;
		for (int i = 1; i <= a.length(); i++) {
			for (int j = 1; j <= b.length(); j++) {
				cost[i][j] = Math.min(Math.min(cost[i - 1][j], cost[i][j - 1]) + 1, cost[i - 1][j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
				if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) cost[i][j] = Math.min(cost[i][j], cost[i - 2][j - 2] + 1);
			}
		}
		return cost[a.length()][b.length()];
	}
}
