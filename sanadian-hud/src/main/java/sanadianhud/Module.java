package sanadianhud;

import com.google.gson.JsonObject;

/** A group that can be switched on and off. */
public abstract class Module extends Group {
	private final boolean standardOn;
	public boolean on;

	protected Module(String id, String name, String about, boolean on) {
		super(id, name, about);
		standardOn = on;
		this.on = on;
	}

	@Override
	public void reset() {
		super.reset();
		on = standardOn;
	}

	@Override
	protected void save(JsonObject saved) {
		saved.addProperty("on", on);
		super.save(saved);
	}

	@Override
	protected void load(JsonObject saved) {
		super.load(saved);
		if (saved.has("on") && saved.get("on").isJsonPrimitive()) on = saved.get("on").getAsBoolean();
	}
}
