package sanadianhud;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/** Settings that belong together: the overall style, or one thing on the screen. */
public abstract class Group {
	public final String id;
	public final String name;
	public final String about;
	private final List<Option> options = new ArrayList<>();

	protected Group(String id, String name, String about) {
		this.id = id;
		this.name = name;
		this.about = about;
	}

	protected final Option.Toggle toggle(String key, String name, String about, boolean standard) {
		return add(new Option.Toggle(key, name, about, standard));
	}

	protected final Option.Slider slider(String key, String name, String about, int min, int max, int standard, String unit) {
		return add(new Option.Slider(key, name, about, min, max, standard, unit));
	}

	protected final Option.Choice choice(String key, String name, String about, String standard, String... choices) {
		return add(new Option.Choice(key, name, about, List.of(choices), List.of(choices).indexOf(standard)));
	}

	protected final Option.Items items(String key, String name, String about, String... standard) {
		return add(new Option.Items(key, name, about, List.of(standard)));
	}

	private <T extends Option> T add(T option) {
		options.add(option);
		return option;
	}

	public List<Option> options() {
		return options;
	}

	/** Called after the player changed an option of this group. */
	public void changed(Option option) {}

	public void reset() {
		options.forEach(Option::reset);
	}

	protected void save(JsonObject saved) {
		for (Option option : options) saved.add(option.key, option.save());
	}

	/** Anything missing or broken keeps its standard value. */
	protected void load(JsonObject saved) {
		for (Option option : options) {
			if (!saved.has(option.key)) continue;
			try {
				option.load(saved.get(option.key));
			} catch (RuntimeException e) {
				SanadianHud.LOGGER.warn("Ignored a broken setting: {} {}", id, option.key);
			}
		}
	}
}
