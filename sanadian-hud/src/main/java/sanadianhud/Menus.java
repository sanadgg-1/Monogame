package sanadianhud;

import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.util.Util;

/** How inventories, buttons and tooltips look. */
public final class Menus extends Group {
	/** The dark letters the game writes on light menus, and what they become on dark ones. */
	private static final Map<Integer, Integer> LABELS = Map.of(0x404040, 0xFFE6E6E8, 0x685E4A, 0xFFA8A8AE, 0x342F25, 0xFF58585E);
	private static final int BUTTON = 0xF0000000 | Style.CARD & 0xFFFFFF;
	private static final int BUTTON_HOT = 0xF8000000 | Style.FIELD & 0xFFFFFF;
	private static final int EDGE = 0x00FFFFFF & Style.LINE;
	private static final int TOOLTIP = 0xF8000000 | Style.WINDOW & 0xFFFFFF;
	private static final float POP_MILLIS = 130;
	private static final float POP_FROM = 0.93F;

	final Option.Toggle dark = toggle("dark", "Dark inventories", "Chests, villagers, anvils and every other container in dark. It also works with your texture pack", true);
	private final Option.Toggle buttons = toggle("buttons", "Modern buttons", "Round buttons, sliders and text fields in every menu", true);
	private final Option.Toggle tooltips = toggle("tooltips", "Modern tooltips", "Round item tooltips in the same dark grey", true);
	private final Option.Toggle pop = toggle("pop", "Opening animation", "Inventories grow into place when they open", true);

	private Object popping;
	private long popStart;

	Menus() {
		super("menus", "Menus", "Inventories, buttons and tooltips");
	}

	@Override
	public void changed(Option option) {
		// The pictures are recoloured while they load.
		if (option == dark) Minecraft.getInstance().reloadResourcePacks();
	}

	public boolean modernButtons() {
		return buttons.on();
	}

	public boolean modernTooltips() {
		return tooltips.on();
	}

	/** The colour for text that the game draws in dark grey on a light inventory. */
	public int label(int color) {
		return dark.on() && Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen ? LABELS.getOrDefault(color & 0xFFFFFF, color) : color;
	}

	/** The size of an inventory right after it was opened. */
	public float popScale(Object screen) {
		if (!pop.on() || !SanadianHud.style().motion.on()) return 1;
		if (popping != screen) {
			popping = screen;
			popStart = Util.getMillis();
		}
		float left = 1 - Math.min(1, (Util.getMillis() - popStart) / POP_MILLIS);
		return 1 - (1 - POP_FROM) * left * left * left;
	}

	public void button(GuiGraphicsExtractor graphics, AbstractWidget widget, float hot, float alpha) {
		Canvas canvas = new Canvas(graphics);
		canvas.alpha = alpha * (widget.active ? 1 : 0.45F);
		float radius = radius(canvas);
		canvas.round(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight(), radius, Colors.mix(BUTTON, BUTTON_HOT, 0.6F * hot));
		canvas.outline(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight(), radius, line(), Colors.mix(EDGE, canvas.style.accent(0.4F), hot));
	}

	public void slider(GuiGraphicsExtractor graphics, AbstractWidget widget, double value, float hot, float alpha) {
		button(graphics, widget, 0, alpha);
		Canvas canvas = new Canvas(graphics);
		canvas.alpha = alpha * (widget.active ? 1 : 0.45F);
		float radius = radius(canvas);
		float end = 8 + (float) value * (widget.getWidth() - 8);
		int fill = Colors.fade(canvas.style.accent(0.4F), 0.45F + 0.25F * hot);
		canvas.round(widget.getX(), widget.getY(), end, widget.getHeight(), radius, fill);
		canvas.round(widget.getX() + end - 5, widget.getY() + 4, 2, widget.getHeight() - 8, 1, 0xFFFFFFFF);
	}

	public void field(GuiGraphicsExtractor graphics, AbstractWidget widget, boolean focused) {
		Canvas canvas = new Canvas(graphics);
		float radius = radius(canvas);
		canvas.round(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight(), radius, BUTTON_HOT);
		canvas.outline(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight(), radius, line(), focused ? canvas.style.accent(0.4F) : EDGE);
	}

	public void checkbox(GuiGraphicsExtractor graphics, int x, int y, int size, boolean selected, float hot, float alpha) {
		Canvas canvas = new Canvas(graphics);
		canvas.alpha = alpha;
		float radius = Math.min(4, radius(canvas));
		canvas.round(x, y, size, size, radius, BUTTON);
		canvas.outline(x, y, size, size, radius, line(), Colors.mix(selected ? canvas.style.accent(0.4F) : Style.TEXT, canvas.style.accent(0.4F), hot));
		if (selected) canvas.round(x + 4, y + 4, size - 8, size - 8, Math.max(0, radius - 2), canvas.style.accent(0.4F));
	}

	public void tooltip(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
		Canvas canvas = new Canvas(graphics);
		float radius = Math.min(5, canvas.style.corners.value());
		canvas.glow(x - 4, y - 4, width + 8, height + 8, radius, 5, 0x70000000);
		canvas.round(x - 4, y - 4, width + 8, height + 8, radius, TOOLTIP);
		canvas.outline(x - 4, y - 4, width + 8, height + 8, radius, 1, Style.LINE);
	}

	/** The thickness of a line around a button, in screen pixels. */
	private static int line() {
		return Math.max(1, Math.round(0.6F * Minecraft.getInstance().getWindow().getGuiScale()));
	}

	private static float radius(Canvas canvas) {
		return Math.min(6, canvas.style.corners.value());
	}
}
