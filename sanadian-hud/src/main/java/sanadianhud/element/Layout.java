package sanadianhud.element;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import sanadianhud.Canvas;
import sanadianhud.Smooth;

/** Gives every element its place, so elements that were not moved never overlap. */
public final class Layout {
	private static final float MARGIN = 4;
	private static final float GAP = 3;
	/** The hotbar with an item in the other hand on the right. */
	private static final float HOTBAR_HALF = 91 + 28;
	private static final int MOST_SHRINKS = 3;
	/** Where the chat ends above the bottom of the screen. */
	private static final int ABOVE_INPUT = 40;
	/** Kit Tracker puts the height of its list in the top left corner here. */
	private static final String KIT_TRACKER_HEIGHT = "kittracker:hud_height";
	/** The same for the box of GSET Macro in the top right corner. */
	private static final String MACRO_HEIGHT = "gsetrunner:hud_height";

	private static long lastUpdate = -2;

	private final Canvas canvas;
	private final List<Element> elements;
	private final boolean preview;
	private final float screenWidth;
	private final float screenHeight;

	private Layout(Canvas canvas, List<Element> elements, boolean preview) {
		this.canvas = canvas;
		this.elements = elements;
		this.preview = preview;
		screenWidth = canvas.graphics.guiWidth();
		screenHeight = canvas.graphics.guiHeight();
	}

	public static void update(Canvas canvas, List<Element> elements, TabList tabList, boolean preview) {
		boolean debug = Minecraft.getInstance().gui.hud.getDebugOverlay().showDebugScreen();
		List<Element> used = elements.stream().filter(element -> {
			element.hide();
			return element.on && element.movable() && !(debug && element.home.y < 1);
		}).toList();
		new Layout(canvas, used, preview).place();
		// Nothing fades in when the whole screen was hidden before.
		boolean sudden = preview || lastUpdate != Smooth.frame() - 1;
		lastUpdate = Smooth.frame();
		for (Element element : used) element.settle(canvas.graphics.guiWidth(), canvas.graphics.guiHeight(), tabList.covers(element) || underChat(element), sudden);
	}

	/** Whether the open chat lies on top of it. */
	private static boolean underChat(Element element) {
		Minecraft client = Minecraft.getInstance();
		if (!(client.gui.screen() instanceof ChatScreen) || element.home.y == 1) return false;
		double scale = client.options.chatScale().get();
		double width = ChatComponent.getWidth(client.options.chatWidth().get()) + 12 * scale;
		double top = client.getWindow().getGuiScaledHeight() - ABOVE_INPUT - ChatComponent.getHeight(client.options.chatHeightFocused().get());
		return element.x() < width && element.y() + element.drawnHeight() > top;
	}

	private void place() {
		for (Element element : elements) {
			if (element.moved()) {
				if (measure(element, 0)) element.placeMoved(screenWidth, screenHeight);
			} else if (element.ownDistance() >= 0) {
				if (measure(element, 0)) element.place((screenWidth - element.drawnWidth()) / 2, screenHeight - element.ownDistance() - element.drawnHeight());
			}
		}
		stack(at(Element.Home.TOP, 0), MARGIN);
		float below = stack(at(Element.Home.TOP_LEFT, 0), below(KIT_TRACKER_HEIGHT));
		middle(at(Element.Home.LEFT, 0), below, screenHeight);

		// The right side can hold a lot at once. It gets smaller when it would not fit, and the last in the corner goes when even that is not enough.
		for (int shrink = 0; ; shrink++) {
			List<Element> middle = at(Element.Home.RIGHT, shrink);
			List<Element> corner = new ArrayList<>(at(Element.Home.BOTTOM_RIGHT, shrink));
			for (int extra = shrink - MOST_SHRINKS; extra > 0 && !corner.isEmpty(); extra--) corner.removeLast().hide();
			float top = stack(at(Element.Home.TOP_RIGHT, shrink), below(MACRO_HEIGHT));
			float bottom = corner(corner);
			middle(middle, top, bottom);
			if (top + total(middle) <= bottom || shrink > MOST_SHRINKS && corner.isEmpty()) break;
		}
	}

	/** Where the first panel of a corner goes, below what another mod shows there. */
	private static float below(String shared) {
		return FabricLoader.getInstance().getObjectShare().get(shared) instanceof Integer height && height > 0 ? height + GAP : MARGIN;
	}

	private boolean measure(Element element, int shrink) {
		element.shrink(shrink);
		canvas.push(0, 0, element.wholeScale());
		boolean shows = element.measure(canvas, preview);
		canvas.pop();
		return shows;
	}

	/** What has something to show at a place and was not moved away from it. */
	private List<Element> at(Element.Home home, int shrink) {
		return elements.stream().filter(element -> element.home == home && !element.moved() && element.ownDistance() < 0 && measure(element, shrink)).toList();
	}

	private static float total(List<Element> elements) {
		float total = 0;
		for (Element element : elements) total += element.drawnHeight() + GAP;
		return total;
	}

	private float across(Element element) {
		return MARGIN + element.home.x * (screenWidth - element.drawnWidth() - 2 * MARGIN);
	}

	/** From the top down. Returns where the next one would go. */
	private float stack(List<Element> elements, float y) {
		for (Element element : elements) {
			element.place(across(element), y);
			y += element.drawnHeight() + GAP;
		}
		return y;
	}

	/** In the middle of the screen, or as close to it as what is above and below allows. */
	private void middle(List<Element> elements, float top, float bottom) {
		float height = total(elements);
		stack(elements, Math.max(top, Math.min((screenHeight - height) / 2, bottom - height)));
	}

	/** Side by side from the corner to the hotbar, then above. Returns the highest point. */
	private float corner(List<Element> elements) {
		float x = screenWidth - MARGIN;
		float bottom = screenHeight - MARGIN;
		float top = bottom;
		for (Element element : elements) {
			if (x < screenWidth - MARGIN && x - element.drawnWidth() < screenWidth / 2 + HOTBAR_HALF) {
				x = screenWidth - MARGIN;
				bottom = top - GAP;
			}
			x -= element.drawnWidth();
			element.place(x, bottom - element.drawnHeight());
			top = Math.min(top, element.y());
			x -= GAP;
		}
		return top - GAP;
	}
}
