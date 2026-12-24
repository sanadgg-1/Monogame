package grindbrain.words;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds numbers in words: "two hundred and fifty", "a stack", "2k" and "3 stacks". */
final class Numbers {
	static final int MOST = 100_000;
	private static final int STACK = 64;
	private static final Map<String, Integer> WORDS = Map.ofEntries(Map.entry("zero", 0), Map.entry("one", 1), Map.entry("two", 2), Map.entry("three", 3), Map.entry("four", 4), Map.entry("five", 5),
			Map.entry("six", 6), Map.entry("seven", 7), Map.entry("eight", 8), Map.entry("nine", 9), Map.entry("ten", 10), Map.entry("eleven", 11), Map.entry("twelve", 12), Map.entry("thirteen", 13),
			Map.entry("fourteen", 14), Map.entry("fifteen", 15), Map.entry("sixteen", 16), Map.entry("seventeen", 17), Map.entry("eighteen", 18), Map.entry("nineteen", 19), Map.entry("twenty", 20),
			Map.entry("thirty", 30), Map.entry("forty", 40), Map.entry("fifty", 50), Map.entry("sixty", 60), Map.entry("seventy", 70), Map.entry("eighty", 80), Map.entry("ninety", 90));
	private static final Map<String, Integer> UNITS = Map.of("stack", STACK, "stacks", STACK, "dozen", 12, "dozens", 12, "hundred", 100, "thousand", 1000, "couple", 2);
	private static final Pattern DIGITS = Pattern.compile("(\\d+|\\d+\\.\\d+(?=k))(k?)");

	private Numbers() {}

	/** The same text with every number in digits. */
	static String digits(String text) {
		String[] words = text.split(" ");
		List<String> result = new ArrayList<>();
		for (int at = 0; at < words.length; ) {
			int end = end(words, at);
			if (end == at) {
				result.add(words[at++]);
				continue;
			}
			long value = value(words, at, end);
			boolean comma = words[end - 1].endsWith(",");
			result.add(Math.min(value, MOST) + (comma ? "," : ""));
			// "a stack of logs" is "64 logs".
			boolean unit = UNITS.containsKey(bare(words[end - 1]));
			at = unit && !comma && end < words.length && words[end].equals("of") ? end + 1 : end;
		}
		return String.join(" ", result);
	}

	private static String bare(String word) {
		return word.endsWith(",") ? word.substring(0, word.length() - 1) : word;
	}

	/** Where the number that starts here ends, or the same place if there is none. */
	private static int end(String[] words, int from) {
		String first = bare(words[from]);
		int at = from;
		if (first.equals("a") || first.equals("half")) {
			at = first.equals("half") && from + 1 < words.length && words[from + 1].equals("a") ? from + 2 : from + 1;
			if (at >= words.length || !UNITS.containsKey(bare(words[at]))) return from;
		} else if (small(first) < 0 && !DIGITS.matcher(first).matches()) {
			return from;
		}
		int last = -1;
		while (at < words.length) {
			String word = bare(words[at]);
			int small = small(word);
			boolean digits = DIGITS.matcher(word).matches();
			boolean unit = UNITS.containsKey(word);
			if (word.equals("and") && last == 100 && at + 1 < words.length && small(bare(words[at + 1])) >= 0) {
				at++;
				continue;
			}
			if (!unit && !(digits && last < 0) && !(small >= 0 && (last < 0 || last >= 100 || last % 10 == 0 && last >= 20 && small < 10))) break;
			last = unit ? word.equals("hundred") || word.equals("thousand") ? 100 : 1000 : digits ? 1 : small;
			at++;
			if (words[at - 1].endsWith(",") || last == 1000) break;
		}
		return at;
	}

	private static long value(String[] words, int from, int to) {
		long whole = 0;
		long part = 0;
		boolean half = false;
		for (int i = from; i < to; i++) {
			String word = bare(words[i]);
			if (word.equals("and") || word.equals("a")) continue;
			Matcher digits = DIGITS.matcher(word);
			if (word.equals("half")) half = true;
			else if (small(word) >= 0) part += small(word);
			else if (digits.matches()) part += (long) Math.min(MOST, Double.parseDouble(digits.group(1)) * (digits.group(2).isEmpty() ? 1 : 1000));
			else if (word.equals("hundred")) part = Math.max(1, part) * 100;
			else {
				whole += Math.max(1, part) * UNITS.get(word);
				part = 0;
			}
		}
		return (whole + part) / (half ? 2 : 1);
	}

	/** "seven" or "twenty-two", or -1. */
	private static int small(String word) {
		String[] two = word.split("-");
		if (two.length == 2 && WORDS.getOrDefault(two[0], 0) >= 20 && WORDS.containsKey(two[1])) return WORDS.get(two[0]) + WORDS.get(two[1]);
		return WORDS.getOrDefault(word, -1);
	}
}
