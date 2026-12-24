package sanadianhud.gui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import sanadianhud.Canvas;
import sanadianhud.Canvas.Type;
import sanadianhud.Colors;
import sanadianhud.SanadianHud;
import sanadianhud.Style;
import sanadianhud.element.Element;

/** Drag the panels to where you want them. */
public final class ArrangeScreen extends Screen {
	private static final float SNAP = 4;
	private static final float MARGIN = 4;
	private static final float SCALE_STEP = 0.1F;
	private static final List<String> HELP = List.of("Drag to move  ·  Scroll to resize  ·  Right click for settings", "Press R over a panel to put it back  ·  Hold Shift to stop snapping  ·  Escape when done");

	private Element held;
	private double gripX;
	private double gripY;
	/** Lines that the held panel snapped to, or -1. */
	private float lineX = -1;
	private float lineY = -1;

	ArrangeScreen() {
		super(Component.literal("Arrange the screen"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		graphics.fill(0, 0, width, height, 0x50000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		Canvas canvas = new Canvas(graphics);
		if (lineX >= 0) canvas.fill(lineX - 0.25F, 0, 0.5F, height, canvas.style.accent(0));
		if (lineY >= 0) canvas.fill(0, lineY - 0.25F, width, 0.5F, canvas.style.accent(1));
		Element hot = held != null ? held : at(mouseX, mouseY);
		for (Element element : SanadianHud.elements()) {
			if (!element.shown() || !element.movable()) continue;
			boolean chosen = element == hot;
			canvas.outline(element.x() - 1, element.y() - 1, element.drawnWidth() + 2, element.drawnHeight() + 2, canvas.style.corners.value() + 1, chosen ? 2 : 1, chosen ? canvas.style.accent(0.4F) : 0x70FFFFFF);
		}
		if (hot != null) {
			String text = hot.name + "  " + Math.round(hot.scale() * 100) + "%";
			float labelWidth = canvas.width(Type.SMALL, text) + 8;
			float x = Math.clamp(hot.x() + hot.drawnWidth() / 2 - labelWidth / 2, 2, width - labelWidth - 2);
			float y = hot.y() > 16 ? hot.y() - 14 : hot.y() + hot.drawnHeight() + 4;
			canvas.round(x, y, labelWidth, 10, 4, Style.WINDOW);
			canvas.text(Type.SMALL, text, x + 4, y + 5, Style.TEXT);
		}
		if (held == null) {
			float helpWidth = 0;
			for (String line : HELP) helpWidth = Math.max(helpWidth, canvas.width(Type.MEDIUM, line));
			float y = height * 0.62F;
			canvas.round((width - helpWidth) / 2 - 10, y - 10, helpWidth + 20, HELP.size() * 12 + 8, 6, 0xF0000000 | Style.WINDOW & 0xFFFFFF);
			for (int i = 0; i < HELP.size(); i++) canvas.centered(Type.MEDIUM, HELP.get(i), width / 2F, y + i * 12, i == 0 ? Style.TEXT : Colors.fade(Style.DIM, 1));
		}
	}

	private Element at(double x, double y) {
		return SanadianHud.elements().reversed().stream()
				.filter(element -> element.shown() && element.movable() && x >= element.x() && x < element.x() + element.drawnWidth() && y >= element.y() && y < element.y() + element.drawnHeight())
				.findFirst().orElse(null);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		Element element = at(event.x(), event.y());
		if (element == null) return false;
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			minecraft.gui.setScreen(new SettingsScreen(element));
		} else if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			held = element;
			gripX = event.x() - element.x();
			gripY = event.y() - element.y();
		}
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double movedX, double movedY) {
		if (held == null) return false;
		float x = (float) (event.x() - gripX);
		float y = (float) (event.y() - gripY);
		lineX = -1;
		lineY = -1;
		if (!event.hasShiftDown()) {
			float[] across = snap(x, held.drawnWidth(), width, true);
			float[] down = snap(y, held.drawnHeight(), height, false);
			x = across[0];
			lineX = across[1];
			y = down[0];
			lineY = down[1];
		}
		held.moveTo(Math.clamp(x, 0, Math.max(0, width - held.drawnWidth())), Math.clamp(y, 0, Math.max(0, height - held.drawnHeight())), width, height);
		return true;
	}

	/** The nearest place in line with the edges of the screen, its middle or another panel, and the line to show. */
	private float[] snap(float at, float size, float screen, boolean across) {
		float[] best = {at, -1};
		float nearest = SNAP;
		nearest = tryLine(best, nearest, at, MARGIN, MARGIN);
		nearest = tryLine(best, nearest, at, (screen - size) / 2, screen / 2);
		nearest = tryLine(best, nearest, at, screen - size - MARGIN, screen - MARGIN);
		for (Element other : SanadianHud.elements()) {
			if (other == held || !other.shown() || !other.movable()) continue;
			float start = across ? other.x() : other.y();
			float end = start + (across ? other.drawnWidth() : other.drawnHeight());
			nearest = tryLine(best, nearest, at, start, start);
			nearest = tryLine(best, nearest, at, end - size, end);
			nearest = tryLine(best, nearest, at, end + 3, end + 1.5F);
			nearest = tryLine(best, nearest, at, start - size - 3, start - 1.5F);
		}
		return best;
	}

	private static float tryLine(float[] best, float nearest, float at, float place, float line) {
		float away = Math.abs(at - place);
		if (away >= nearest) return nearest;
		best[0] = place;
		best[1] = line;
		return away;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		held = null;
		lineX = -1;
		lineY = -1;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		Element element = held != null ? held : at(x, y);
		if (element == null) return false;
		element.setScale(Math.round((element.scale() + Math.signum((float) scrollY) * SCALE_STEP) * 10) / 10F);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_R) {
			double x = minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
			double y = minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
			Element element = at(x, y);
			if (element != null) element.moveHome();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(new SettingsScreen(SanadianHud.style()));
	}

	@Override
	public void removed() {
		SanadianHud.save();
	}
}
