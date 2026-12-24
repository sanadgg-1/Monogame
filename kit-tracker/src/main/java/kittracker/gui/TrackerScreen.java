package kittracker.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import kittracker.KitTracker;
import kittracker.Tracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** What all pages share: tabs, a scrolling list, and small clickable areas inside its rows. */
abstract class TrackerScreen extends Screen {
	static final int WHITE = 0xFFFFFFFF;
	static final int GREY = 0xFFA0A0A0;
	static final int GREEN = 0xFF55FF55;
	static final int YELLOW = 0xFFFFE155;
	static final int RED = 0xFFFF6B6B;
	private static final int ROW = 0x60000000;
	private static final int ROW_HOVERED = 0x90404040;
	private static final int REFRESH_TICKS = 10;
	private static final int SCROLL_STEP = 16;

	/** A clickable area that only exists while its row is drawn. */
	private record Zone(int x, int y, int width, int height, Consumer<MouseButtonEvent> action) {
		boolean contains(double mouseX, double mouseY) {
			return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
		}
	}

	final Tracker tracker = KitTracker.tracker();
	int left;
	int panelWidth;
	int listTop = 60;
	private int listBottom;
	private double scroll;
	private int contentHeight;
	private int ticks;
	private final List<Zone> zones = new ArrayList<>();
	private List<Component> tooltip = List.of();

	TrackerScreen(String title) {
		super(Component.literal(title));
	}

	@Override
	protected void init() {
		panelWidth = Math.min(width - 16, 420);
		left = (width - panelWidth) / 2;
		listBottom = height - 30;
		tracker.refresh();
		int tab = Math.min(90, panelWidth / 3);
		int x = width / 2 - tab * 3 / 2;
		tab(x, tab, "Kit", KitScreen.class, KitScreen::new);
		tab(x + tab, tab, "Plan", PlanScreen.class, PlanScreen::new);
		tab(x + tab * 2, tab, "Storage", StorageScreen.class, StorageScreen::new);
	}

	private void tab(int x, int tabWidth, String name, Class<? extends TrackerScreen> page, Supplier<TrackerScreen> open) {
		Button button = button(x, 6, tabWidth - 2, name, null, () -> minecraft.gui.setScreen(open.get()));
		button.active = getClass() != page;
	}

	Button button(int x, int y, int buttonWidth, String text, String help, Runnable action) {
		Button.Builder builder = Button.builder(Component.literal(text), pressed -> action.run()).bounds(x, y, buttonWidth, 18);
		if (help != null) builder.tooltip(Tooltip.create(Component.literal(help)));
		return addRenderableWidget(builder.build());
	}

	/** Buttons side by side across the bottom. */
	void footer(Button... buttons) {
		int each = panelWidth / buttons.length;
		for (int i = 0; i < buttons.length; i++) {
			buttons[i].setX(left + i * each);
			buttons[i].setY(height - 24);
			buttons[i].setWidth(each - (i < buttons.length - 1 ? 2 : 0));
		}
	}

	@Override
	public void tick() {
		if (++ticks % REFRESH_TICKS == 0 && tracker.storage() != null) tracker.refresh();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean isInGameUi() {
		return true;
	}

	/** Closes with the key that opened it, unless the player is typing. */
	@Override
	public boolean keyPressed(KeyEvent event) {
		if (super.keyPressed(event)) return true;
		if (!KitTracker.isOpenKey(event) || getFocused() instanceof net.minecraft.client.gui.components.EditBox) return false;
		minecraft.gui.setScreen(null);
		return true;
	}

	// List

	interface RowDrawer {
		void draw(GuiGraphicsExtractor graphics, int index, int y, boolean hovered);
	}

	/** Draws the rows that fit and remembers their clickable areas. Call once per frame. */
	void list(GuiGraphicsExtractor graphics, int rows, int rowHeight, int mouseX, int mouseY, RowDrawer drawer) {
		contentHeight = rows * rowHeight;
		scroll = Math.clamp(scroll, 0, maxScroll());
		graphics.enableScissor(left, listTop, left + panelWidth, listBottom);
		for (int i = 0; i < rows; i++) {
			int y = listTop + i * rowHeight - (int) scroll;
			if (y + rowHeight < listTop || y > listBottom) continue;
			boolean hovered = inList(mouseX, mouseY) && mouseX < left + panelWidth - 6 && mouseY >= y && mouseY < y + rowHeight;
			graphics.fill(left, y, left + panelWidth - 6, y + rowHeight - 1, hovered ? ROW_HOVERED : ROW);
			drawer.draw(graphics, i, y, hovered);
		}
		graphics.disableScissor();
		if (maxScroll() > 0) {
			int track = listBottom - listTop;
			int thumb = Math.max(12, track * track / contentHeight);
			int y = listTop + (int) ((track - thumb) * scroll / maxScroll());
			graphics.fill(left + panelWidth - 4, listTop, left + panelWidth, listBottom, ROW);
			graphics.fill(left + panelWidth - 4, y, left + panelWidth, y + thumb, GREY);
		}
	}

	private int maxScroll() {
		return Math.max(0, contentHeight - (listBottom - listTop));
	}

	private boolean inList(double x, double y) {
		return x >= left && x < left + panelWidth && y >= listTop && y < listBottom;
	}

	void scrollToTop() {
		scroll = 0;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
		if (super.mouseScrolled(x, y, horizontal, vertical)) return true;
		scroll = Math.clamp(scroll - vertical * SCROLL_STEP, 0, maxScroll());
		return true;
	}

	/** Makes part of a row clickable. Later areas win where they overlap. */
	void zone(int x, int y, int zoneWidth, int zoneHeight, Consumer<MouseButtonEvent> action) {
		zones.add(new Zone(x, y, zoneWidth, zoneHeight, action));
	}

	/** A small button inside a row. */
	void smallButton(GuiGraphicsExtractor graphics, int x, int y, String text, int mouseX, int mouseY, Consumer<MouseButtonEvent> action) {
		boolean hovered = inList(mouseX, mouseY) && mouseX >= x && mouseX < x + 12 && mouseY >= y && mouseY < y + 12;
		graphics.fill(x, y, x + 12, y + 12, hovered ? 0xFF707070 : 0xFF404040);
		graphics.centeredText(font, text, x + 6, y + 2, WHITE);
		zone(x, y, 12, 12, action);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		setFocused(null);
		if (!inList(event.x(), event.y())) return false;
		for (int i = zones.size() - 1; i >= 0; i--) {
			if (zones.get(i).contains(event.x(), event.y())) {
				zones.get(i).action().accept(event);
				tracker.refresh();
				return true;
			}
		}
		return false;
	}

	// Drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		zones.clear();
		tooltip = List.of();
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		draw(graphics, mouseX, mouseY);
		if (!tooltip.isEmpty()) graphics.setComponentTooltipForNextFrame(font, tooltip, mouseX, mouseY);
	}

	abstract void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY);

	void tooltip(List<Component> lines) {
		tooltip = lines;
	}

	/** Text cut to fit, with dots when something is missing. */
	void text(GuiGraphicsExtractor graphics, String text, int x, int y, int maxWidth, int color) {
		graphics.text(font, shorten(text, maxWidth), x, y, color);
	}

	String shorten(String text, int maxWidth) {
		return font.width(text) <= maxWidth ? text : font.plainSubstrByWidth(text, maxWidth - font.width("...")) + "...";
	}

	void rightText(GuiGraphicsExtractor graphics, String text, int right, int y, int color) {
		graphics.text(font, text, right - font.width(text), y, color);
	}

	void message(GuiGraphicsExtractor graphics, String... lines) {
		int y = listTop + 24;
		for (String line : lines) {
			graphics.centeredText(font, line, width / 2, y, GREY);
			y += 12;
		}
	}

	static void bar(GuiGraphicsExtractor graphics, int x, int y, int barWidth, double filled) {
		graphics.fill(x, y, x + barWidth, y + 3, 0xFF303030);
		graphics.fill(x, y, x + (int) Math.floor(barWidth * Math.min(1, filled)), y + 3, filled >= 1 ? GREEN : YELLOW);
	}
}
