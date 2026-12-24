package sanadianhud.gui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Canvas.Type;
import sanadianhud.Style;
import sanadianhud.feature.Place;
import sanadianhud.feature.Places;

/** The list of saved spots, and a field to save a new one. */
public final class PlacesScreen extends WindowScreen {
	private static final float MOST_WIDTH = 320;
	private static final float MOST_HEIGHT = 250;
	private static final float ROW = 26;
	private static final float GAP = 5;
	private static final float EDGE = 8;
	private static final float ADD_WIDTH = 62;
	private static final int LONGEST_NAME = 28;
	private static final long SURE_MILLIS = 2500;

	private final Places places;
	/** What is typed in: the name of a new spot, or of the one that is renamed. */
	private String text = "";
	private boolean typing = true;
	private Place renamed;
	/** This click ended renaming, so it does not also save a new spot. */
	private boolean justRenamed;
	private Place removing;
	private long removingSince;
	private final Scroll scroll = new Scroll();
	private float listHeight;

	public PlacesScreen(Places places) {
		super(Component.literal("Waypoints"), MOST_WIDTH, MOST_HEIGHT);
		this.places = places;
	}

	@Override
	void content(Canvas canvas, GuiGraphicsExtractor graphics) {
		canvas.text(Type.TITLE, "WAYPOINTS", left + 8.5F, top + 17, Style.TEXT);
		float fieldLeft = left + 88;
		float fieldWidth = windowWidth - 88 - ADD_WIDTH - 2 * EDGE + 2;
		field(canvas, renamed == null ? text : "", renamed == null && typing, "Name this spot...", fieldLeft, top + 9, fieldWidth, 18, () -> {
			renamed = null;
			text = "";
		});
		boolean hot = add(left + windowWidth - EDGE - ADD_WIDTH, top + 9, ADD_WIDTH, 18, button -> {
			if (!justRenamed) save();
		});
		canvas.round(left + windowWidth - EDGE - ADD_WIDTH, top + 9, ADD_WIDTH, 18, 5, Colors.mix(canvas.style.accent(0), canvas.style.accent(1), motion("save", hot)));
		canvas.centered(Type.BOLD, "Save here", left + windowWidth - EDGE - ADD_WIDTH / 2, top + 18, Style.TEXT);
		canvas.fill(left, top + HEADER, windowWidth, windowHeight - HEADER - 6, Style.DEEP);
		canvas.round(left, top + windowHeight - 12, windowWidth, 12, 5, Style.DEEP);

		startScroll(graphics);
		List<Place> all = List.copyOf(places.here());
		listHeight = all.size() * (ROW + GAP) + GAP;
		float y = clipTop + GAP - scroll.at(listHeight);
		for (Place place : all) {
			if (y + ROW > clipTop && y < clipBottom) row(canvas, place, left + EDGE, y, windowWidth - 2 * EDGE);
			y += ROW + GAP;
		}
		if (all.isEmpty()) {
			canvas.centered(Type.MEDIUM, "No waypoints in this world yet", left + windowWidth / 2, clipTop + 40, Style.TEXT);
			canvas.centered(Type.SMALL, "Give this spot a name and press Enter", left + windowWidth / 2, clipTop + 52, Style.DIM);
		}
		endScroll(graphics);
		scrollbar(canvas, left + windowWidth - 4, scroll.at(listHeight), listHeight);
	}

	private void field(Canvas canvas, String shown, boolean active, String hint, float x, float y, float width, float height, Runnable click) {
		add(x, y, width, height, button -> {
			click.run();
			typing = true;
		});
		canvas.round(x, y, width, height, 5, Style.FIELD);
		if (active) canvas.outline(x, y, width, height, 5, Math.max(1, Math.round(0.6F * pixels())), canvas.style.accent(0.5F));
		boolean blink = active && Util.getMillis() / 500 % 2 == 0;
		if (shown.isEmpty() && !blink) canvas.text(Type.MEDIUM, hint, x + 6.5F, y + height / 2, Style.DIM);
		else canvas.text(Type.MEDIUM, shown + (blink ? "|" : ""), x + 6.5F, y + height / 2, Style.TEXT);
	}

	private void row(Canvas canvas, Place place, float x, float y, float width) {
		boolean here = place.canReach(places.dimension());
		float middle = y + ROW / 2;
		float cross = x + width - 15;
		float eye = cross - WindowScreen.SWITCH_WIDTH - 8;
		boolean overCross = add(cross - 4, y, 19, ROW, button -> remove(place));
		boolean overEye = add(eye - 3, y, WindowScreen.SWITCH_WIDTH + 6, ROW, button -> {
			place.hidden = !place.hidden;
			places.write();
		});
		boolean overDot = add(x, y, 20, ROW, button -> {
			int next = Places.COLORS.indexOf(place.color) + (button == RIGHT ? -1 : 1);
			place.color = Places.COLORS.get(Math.floorMod(next, Places.COLORS.size()));
			places.write();
		});
		boolean hot = add(x, y, width, ROW, button -> {
			renamed = place;
			text = place.name;
			typing = true;
		});
		String key = place.x + "/" + place.y + "/" + place.z + "/" + place.name;
		canvas.round(x, y, width, ROW, 5, Colors.mix(Style.CARD, Style.CARD_HOT, motion("row " + key, hot)));
		float dot = 7 + 2 * motion("dot " + key, overDot);
		canvas.round(x + 10 - dot / 2, middle - dot / 2, dot, dot, dot / 2, place.color);

		String away = "";
		if (here) {
			Vec3 at = place.in(places.dimension());
			away = Math.round(Math.sqrt(at.distanceToSqr(minecraft.player.position()))) + " m";
		}
		float room = eye - x - 30 - canvas.width(Type.MEDIUM, away);
		if (renamed == place) canvas.text(Type.MEDIUM, text + (Util.getMillis() / 500 % 2 == 0 ? "|" : ""), x + 20, middle - 4.5F, canvas.style.accent(0.5F));
		else canvas.text(Type.MEDIUM, canvas.fit(Type.MEDIUM, place.name, room), x + 20, middle - 4.5F, place.hidden ? Style.DIM : Style.TEXT);
		canvas.text(Type.SMALL, place.x + "  " + place.y + "  " + place.z + "   " + place.dimensionName(), x + 20, middle + 5, Style.DIM);
		canvas.right(Type.MEDIUM, away, eye - 7, middle, Style.DIM);
		toggle(canvas, key, !place.hidden, overEye, eye, middle);

		boolean sure = isSure(place);
		int color = sure || overCross ? Style.BAD : 0xFFF0F0F0;
		if (sure) {
			canvas.centered(Type.SMALL, "sure?", cross + 4, middle, color);
		} else {
			canvas.line(cross + 1.5F, middle - 2.5F, cross + 6.5F, middle + 2.5F, 1.1F, color);
			canvas.line(cross + 6.5F, middle - 2.5F, cross + 1.5F, middle + 2.5F, 1.1F, color);
		}
	}

	private boolean isSure(Place place) {
		return removing == place && Util.getMillis() - removingSince < SURE_MILLIS;
	}

	/** The second click removes it. */
	private void remove(Place place) {
		if (isSure(place)) {
			places.here().remove(place);
			places.write();
			removing = null;
			return;
		}
		removing = place;
		removingSince = Util.getMillis();
	}

	private void save() {
		if (renamed != null) {
			if (!text.isBlank()) renamed.name = text.strip();
			renamed = null;
			places.write();
		} else {
			places.add(text);
			scroll.toTop();
		}
		text = "";
	}

	@Override
	void clicking() {
		justRenamed = renamed != null;
		if (renamed != null && !text.isBlank()) save();
		renamed = null;
		typing = false;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		scroll.by((float) -scrollY * SCROLL_STEP);
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!typing || text.length() >= LONGEST_NAME || !event.isAllowedChatCharacter()) return false;
		text += event.codepointAsString();
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (!typing) {
			if (places.isKey(event)) onClose();
			return places.isKey(event) || super.keyPressed(event);
		}
		switch (event.key()) {
			case InputConstants.KEY_BACKSPACE -> text = event.hasControlDown() || text.isEmpty() ? "" : text.substring(0, text.offsetByCodePoints(text.length(), -1));
			case InputConstants.KEY_RETURN -> save();
			case InputConstants.KEY_ESCAPE -> {
				if (renamed == null) return super.keyPressed(event);
				renamed = null;
				text = "";
			}
			default -> {}
		}
		return true;
	}
}
