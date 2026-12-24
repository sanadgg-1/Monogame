package sanadianhud;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;

/** One setting. It keeps its own value and knows how to save it. */
public abstract sealed class Option {
	public final String key;
	public final String name;
	public final String about;

	private Option(String key, String name, String about) {
		this.key = key;
		this.name = name;
		this.about = about;
	}

	abstract JsonElement save();

	abstract void load(JsonElement saved);

	public abstract void reset();

	public static final class Toggle extends Option {
		private final boolean standard;
		private boolean on;

		Toggle(String key, String name, String about, boolean standard) {
			super(key, name, about);
			this.standard = standard;
			on = standard;
		}

		public boolean on() {
			return on;
		}

		public void set(boolean on) {
			this.on = on;
		}

		@Override
		JsonElement save() {
			return new JsonPrimitive(on);
		}

		@Override
		void load(JsonElement saved) {
			on = saved.getAsBoolean();
		}

		@Override
		public void reset() {
			on = standard;
		}
	}

	public static final class Slider extends Option {
		public final int min;
		public final int max;
		public final String unit;
		private final int standard;
		private int value;

		Slider(String key, String name, String about, int min, int max, int standard, String unit) {
			super(key, name, about);
			this.min = min;
			this.max = max;
			this.unit = unit;
			this.standard = standard;
			value = standard;
		}

		public int value() {
			return value;
		}

		public void set(int value) {
			this.value = Math.clamp(value, min, max);
		}

		@Override
		JsonElement save() {
			return new JsonPrimitive(value);
		}

		@Override
		void load(JsonElement saved) {
			set(saved.getAsInt());
		}

		@Override
		public void reset() {
			value = standard;
		}
	}

	public static final class Choice extends Option {
		public final List<String> choices;
		private final int standard;
		private int index;

		Choice(String key, String name, String about, List<String> choices, int standard) {
			super(key, name, about);
			this.choices = choices;
			this.standard = standard;
			index = standard;
		}

		public int index() {
			return index;
		}

		public String chosen() {
			return choices.get(index);
		}

		public boolean is(String choice) {
			return chosen().equals(choice);
		}

		public void set(int index) {
			this.index = Math.floorMod(index, choices.size());
		}

		@Override
		JsonElement save() {
			return new JsonPrimitive(chosen());
		}

		@Override
		void load(JsonElement saved) {
			int found = choices.indexOf(saved.getAsString());
			index = found < 0 ? standard : found;
		}

		@Override
		public void reset() {
			index = standard;
		}
	}

	/** A list of item ids that the player can add to with the item in their hand. */
	public static final class Items extends Option {
		private final List<String> standard;
		private final List<String> ids = new ArrayList<>();

		Items(String key, String name, String about, List<String> standard) {
			super(key, name, about);
			this.standard = standard;
			ids.addAll(standard);
		}

		public List<String> ids() {
			return ids;
		}

		@Override
		JsonElement save() {
			JsonArray saved = new JsonArray();
			ids.forEach(saved::add);
			return saved;
		}

		@Override
		void load(JsonElement saved) {
			List<String> loaded = saved.getAsJsonArray().asList().stream().map(JsonElement::getAsString).toList();
			ids.clear();
			ids.addAll(loaded);
		}

		@Override
		public void reset() {
			ids.clear();
			ids.addAll(standard);
		}
	}
}
