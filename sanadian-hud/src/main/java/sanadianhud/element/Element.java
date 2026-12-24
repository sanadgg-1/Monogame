package sanadianhud.element;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import sanadianhud.Canvas;
import sanadianhud.Module;
import sanadianhud.Smooth;

/** Something on the screen that can be switched off, moved and resized. */
public abstract class Element extends Module {
	/** Where an element sits until the player moves it. {@link Layout} keeps those at the same place apart. */
	public enum Home {
		TOP_LEFT(0, 0), TOP(0.5F, 0), TOP_RIGHT(1, 0), LEFT(0, 0.5F), CENTER(0.5F, 0.5F), RIGHT(1, 0.5F), BOTTOM_LEFT(0, 1), BOTTOM(0.5F, 1), BOTTOM_RIGHT(1, 1);

		public final float x;
		public final float y;

		Home(float x, float y) {
			this.x = x;
			this.y = y;
		}

		static Home near(float x, float y) {
			return values()[Math.min(2, (int) (Math.clamp(y, 0F, 0.999F) * 3)) * 3 + Math.min(2, (int) (Math.clamp(x, 0F, 0.999F) * 3))];
		}
	}

	public static final float MIN_SCALE = 0.5F;
	public static final float MAX_SCALE = 3;

	protected final Minecraft client = Minecraft.getInstance();
	public final Home home;
	private final float standardScale;

	private boolean moved;
	private Home anchor;
	private float offsetX;
	private float offsetY;
	private float scale;
	/** How many steps smaller than chosen it is, because there is too little room. */
	private int shrink;

	// Where it is on the screen right now, set by the layout.
	private boolean shown;
	private float x;
	private float y;
	protected float width;
	protected float height;

	// Where it is drawn, on its way to that place.
	private final Smooth across = new Smooth(18);
	private final Smooth down = new Smooth(18);
	private final Smooth appear = new Smooth(18);
	private float drawnX;
	private float drawnY;
	private long settledIn = -2;
	private float settledWidth;
	private float settledHeight;
	private float settledScale;

	protected Element(String id, String name, String about, Home home, float scale, boolean on) {
		super(id, name, about, on);
		this.home = home;
		standardScale = scale;
		this.scale = scale;
		anchor = home;
	}

	/**
	 * Works out what to show and sets the size. Called once per frame.
	 *
	 * @param preview whether the player is arranging the screen, so an example should be shown when there is nothing
	 * @return false when there is nothing to show
	 */
	public abstract boolean measure(Canvas canvas, boolean preview);

	/** Draws at 0, 0. */
	protected abstract void draw(Canvas canvas);

	/** False for elements that have their own place, such as the tab list. */
	public boolean movable() {
		return true;
	}

	/** For what belongs to the hotbar: how far from the bottom it sits when it was not moved. Negative for the rest. */
	protected float ownDistance() {
		return -1;
	}

	public final void drawInPlace(Canvas canvas) {
		if (!shown) return;
		canvas.seen(appear.value()).pushWhole(drawnX, drawnY, wholeScale());
		draw(canvas);
		canvas.pop();
	}

	/**
	 * Slides it to the place it was given, once every element has one.
	 *
	 * @param hidden whether something is on top of it
	 * @param sudden whether it should be there at once, such as while the player drags it
	 */
	void settle(float screenWidth, float screenHeight, boolean hidden, boolean sudden) {
		if (!shown) return;
		Home side = moved ? anchor : home;
		// The edge or middle that it keeps when its size changes.
		float acrossNow = x + side.x * drawnWidth();
		float downNow = y + side.y * drawnHeight();
		boolean stayed = settledIn == Smooth.frame() - 1;
		if (sudden || !stayed || screenWidth != settledWidth || screenHeight != settledHeight || wholeScale() != settledScale) {
			across.jump(acrossNow);
			down.jump(downNow);
		}
		if (sudden) appear.jump(1);
		else if (!stayed) appear.enter(0, 1);
		drawnX = across.to(acrossNow) - side.x * drawnWidth();
		drawnY = down.to(downNow) - side.y * drawnHeight();
		appear.to(1);
		settledIn = Smooth.frame();
		settledWidth = screenWidth;
		settledHeight = screenHeight;
		settledScale = wholeScale();
		if (hidden) hide();
	}

	// Place

	void hide() {
		shown = false;
	}

	void place(float x, float y) {
		this.x = x;
		this.y = y;
		shown = true;
	}

	void placeMoved(float screenWidth, float screenHeight) {
		place(anchor.x * (screenWidth - drawnWidth()) + offsetX, anchor.y * (screenHeight - drawnHeight()) + offsetY);
		x = Math.clamp(x, 0, Math.max(0, screenWidth - drawnWidth()));
		y = Math.clamp(y, 0, Math.max(0, screenHeight - drawnHeight()));
	}

	/** Moves its top left corner. It keeps its distance to the nearest edge or corner when the window changes. */
	public void moveTo(float x, float y, float screenWidth, float screenHeight) {
		moved = true;
		anchor = Home.near((x + drawnWidth() / 2) / screenWidth, (y + drawnHeight() / 2) / screenHeight);
		offsetX = x - anchor.x * (screenWidth - drawnWidth());
		offsetY = y - anchor.y * (screenHeight - drawnHeight());
	}

	public void moveHome() {
		moved = false;
		scale = standardScale;
	}

	public void setScale(float scale) {
		this.scale = Math.clamp(scale, MIN_SCALE, MAX_SCALE);
	}

	public float scale() {
		return scale;
	}

	void shrink(int steps) {
		shrink = steps;
	}

	float wholeScale() {
		return Canvas.wholeScale(scale, shrink);
	}

	public boolean moved() {
		return moved;
	}

	public boolean shown() {
		return shown;
	}

	public float x() {
		return x;
	}

	public float y() {
		return y;
	}

	public float drawnWidth() {
		return width * wholeScale();
	}

	public float drawnHeight() {
		return height * wholeScale();
	}

	// Saving

	@Override
	public void reset() {
		super.reset();
		moveHome();
	}

	@Override
	public void save(JsonObject saved) {
		super.save(saved);
		if (scale != standardScale) saved.addProperty("scale", scale);
		if (moved) {
			saved.addProperty("anchor", anchor.name());
			saved.addProperty("x", offsetX);
			saved.addProperty("y", offsetY);
		}
	}

	@Override
	public void load(JsonObject saved) {
		super.load(saved);
		try {
			if (saved.has("scale")) setScale(saved.get("scale").getAsFloat());
			if (saved.has("anchor")) {
				anchor = Home.valueOf(saved.get("anchor").getAsString());
				offsetX = saved.get("x").getAsFloat();
				offsetY = saved.get("y").getAsFloat();
				moved = true;
			}
		} catch (RuntimeException e) {
			moveHome();
		}
	}
}
