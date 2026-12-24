package grindbrain.words;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ways to say one thing, written in a short form: {@code (a|b)} is one of these words, {@code [a|b]} may be left out,
 * {@code [a|b]+} may come any number of times, {@code #} is a number and {@code *} is any text.
 */
final class Phrase {
	private final List<Pattern> patterns = new ArrayList<>();

	Phrase(String... forms) {
		for (String form : forms) patterns.add(Pattern.compile(compile(form)));
	}

	private static String compile(String form) {
		StringBuilder regex = new StringBuilder();
		StringBuilder word = new StringBuilder();
		for (int i = 0; i <= form.length(); i++) {
			char c = i < form.length() ? form.charAt(i) : ' ';
			if ("()[]|# *".indexOf(c) < 0) {
				word.append(c);
				continue;
			}
			// Every word carries the space behind it, so words that are left out leave nothing.
			if (!word.isEmpty()) regex.append(Pattern.quote(word + " "));
			word.setLength(0);
			switch (c) {
				case '(', '[' -> regex.append("(?:");
				case '|' -> regex.append('|');
				case ')' -> regex.append(')');
				case ']' -> {
					boolean often = i + 1 < form.length() && form.charAt(i + 1) == '+';
					regex.append(often ? ")*" : ")?");
					if (often) i++;
				}
				case '#' -> regex.append("(\\d+) ");
				case '*' -> regex.append("(.+?) ");
				default -> {}
			}
		}
		return regex.toString();
	}

	boolean matches(String text) {
		return find(text) != null;
	}

	/** @return the text or number this phrase asks for, empty if it was left out, or null if the text says something else */
	String find(String text) {
		for (Pattern pattern : patterns) {
			Matcher matcher = pattern.matcher(text + " ");
			if (!matcher.matches()) continue;
			for (int group = 1; group <= matcher.groupCount(); group++) if (matcher.group(group) != null) return matcher.group(group);
			return "";
		}
		return null;
	}
}
