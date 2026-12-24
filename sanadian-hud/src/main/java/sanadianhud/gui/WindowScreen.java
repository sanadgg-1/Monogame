package sanadianhud.gui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import sanadianhud.Canvas;
import sanadianhud.Canvas.Type;
import sanadianhud.Colors;
import sanadianhud.Smooth;
import sanadianhud.Style;

/** A dark window in the middle of the screen. It has a size of its own, because it would cover everything at a large GUI scale. */
abstract class WindowScreen extends Screen {
	static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;
	static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
	static final float HEADER = 34;
	static final float FIELD_HEIGHT = 15;
	static final float SCROLL_STEP = 22;
	/** The largest part of the game's window that it covers. */
	private static final float WIDEST = 0.75F;
	private static final float HIGHEST = 0.84F;
	private static final float WINDOW_RADIUS = 5;
	private static final float SMALLEST_EDGE = 12;
	private static final float SWITCH_HEIGHT = 9;
	static final float SWITCH_WIDTH = 16;

	/** Somewhere that can be clicked, only inside the part of the screen that scrolls with it. */
	private record Spot(float x, float y, float width, float height, float top, float bottom, IntConsumer click) {
		boolean has(double mouseX, double mouseY) {
			return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height && mouseY >= top && mouseY < bottom;
		}
	}

	/** How far a list is scrolled. */
	final class Scroll {
		private final Smooth shown = new Smooth(18);
		private float goal;

		void by(float distance) {
			goal += distance;
		}

		void toTop() {
			goal = 0;
			shown.jump(0);
		}

		/** Where it is in this frame, on a whole pixel so that everything in the list moves together. */
		float at(float contentHeight) {
			goal = Math.clamp(goal, 0, Math.max(0, contentHeight - (clipBottom - clipTop)));
			return Math.round(shown.to(goal) * pixels()) / pixels();
		}
	}

	private final float mostWidth;
	private final float mostHeight;
	private final List<Spot> spots = new ArrayList<>();
	private final Map<String, Smooth> motions = new HashMap<>();
	float scale;
	double mouseX;
	double mouseY;
	float left;
	float top;
	float windowWidth;
	float windowHeight;
	float clipTop;
	float clipBottom;

	WindowScreen(Component title, float mostWidth, float mostHeight) {
		super(title);
		this.mostWidth = mostWidth;
		this.mostHeight = mostHeight;
	}

	/** Draws what is in the window, which is already there. */
	abstract void content(Canvas canvas, GuiGraphicsExtractor graphics);

	/** Whether the mouse is held on something, so nothing else lights up. */
	boolean isHolding() {
		return false;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		int guiScale = minecraft.getWindow().getGuiScale();
		int pixels = (int) Math.max(Math.min(2, guiScale), Math.min(minecraft.getWindow().getWidth() * WIDEST / mostWidth, minecraft.getWindow().getHeight() * HIGHEST / mostHeight));
		scale = (float) pixels / guiScale;
		this.mouseX = mouseX / scale;
		this.mouseY = mouseY / scale;
		spots.clear();
		windowWidth = Math.min(width / scale - SMALLEST_EDGE, mostWidth);
		windowHeight = Math.min(height / scale - SMALLEST_EDGE, mostHeight);
		left = Math.round((width / scale - windowWidth) / 2);
		top = Math.round((height / scale - windowHeight) / 2);
		clipTop = top;
		clipBottom = top + windowHeight;
		Canvas canvas = new Canvas(graphics);
		canvas.push(0, 0, scale);
		canvas.glow(left, top, windowWidth, windowHeight, WINDOW_RADIUS, 12, 0xA0000000);
		canvas.round(left, top, windowWidth, windowHeight, WINDOW_RADIUS, Style.WINDOW);
		content(canvas, graphics);
		canvas.pop();
	}

	/** Only the part below the header is drawn and clicked until {@link #endScroll}. */
	void startScroll(GuiGraphicsExtractor graphics) {
		clipTop = top + HEADER + 1;
		graphics.enableScissor((int) left, (int) Math.ceil(clipTop), (int) Math.ceil(left + windowWidth), (int) clipBottom);
	}

	static void endScroll(GuiGraphicsExtractor graphics) {
		graphics.disableScissor();
	}

	/** Screen pixels per unit of this window. */
	float pixels() {
		return minecraft.getWindow().getGuiScale() * scale;
	}

	/** Returns whether the mouse is over it. */
	boolean add(float x, float y, float spotWidth, float spotHeight, IntConsumer click) {
		Spot spot = new Spot(x, y, spotWidth, spotHeight, clipTop, clipBottom, click);
		spots.add(spot);
		return !isHolding() && spot.has(mouseX, mouseY);
	}

	void button(Canvas canvas, String text, float x, float y, float buttonWidth, Runnable click) {
		boolean hot = add(x, y, buttonWidth, FIELD_HEIGHT, button -> click.run());
		canvas.round(x, y, buttonWidth, FIELD_HEIGHT, 4, Colors.mix(Style.FIELD, 0xFF434343, motion("button " + text, hot)));
		canvas.centered(Type.MEDIUM, text, x + buttonWidth / 2, y + FIELD_HEIGHT / 2, Style.TEXT);
	}

	/** Glides between 0 and 1 when something in the window goes on or off. */
	float motion(String key, boolean on) {
		return motions.computeIfAbsent(key, name -> new Smooth(20)).to(on ? 1 : 0);
	}

	float motion(String key, float goal) {
		return motions.computeIfAbsent(key, name -> new Smooth(24)).to(goal);
	}

	/** A line around a pill with a dot that slides to the side. */
	void toggle(Canvas canvas, String key, boolean on, boolean hot, float x, float middle) {
		float at = motion(key, on);
		int color = Colors.mix(hot ? 0xFFFFFFFF : 0xFFF0F0F0, canvas.style.accent(0.5F), at);
		float y = middle - SWITCH_HEIGHT / 2;
		canvas.outline(x, y, SWITCH_WIDTH, SWITCH_HEIGHT, SWITCH_HEIGHT / 2, Math.max(1, Math.round(1.1F * pixels())), color);
		canvas.round(x + 2.5F + at * (SWITCH_WIDTH - 9), y + 2.5F, 4, 4, 2, color);
	}

	void scrollbar(Canvas canvas, float x, float scroll, float contentHeight) {
		float room = clipBottom - clipTop;
		if (contentHeight <= room) return;
		float barHeight = Math.max(12, room * room / contentHeight);
		canvas.round(x, clipTop + scroll / (contentHeight - room) * (room - barHeight), 2, barHeight, 1, 0xFF45454A);
	}

	/** Called before a click does anything. */
	void clicking() {}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() != LEFT && event.button() != RIGHT) return false;
		mouseX = event.x() / scale;
		mouseY = event.y() / scale;
		clicking();
		for (Spot spot : List.copyOf(spots)) {
			if (!spot.has(mouseX, mouseY)) continue;
			spot.click.accept(event.button());
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.2F, 0.15F));
			return true;
		}
		return false;
	}
}
