package sanadianhud.gui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import sanadianhud.Canvas;
import sanadianhud.Canvas.Type;
import sanadianhud.Colors;
import sanadianhud.Group;
import sanadianhud.Option;
import sanadianhud.SanadianHud;
import sanadianhud.Smooth;
import sanadianhud.Style;
import sanadianhud.element.Element;

/** Every setting: pages on the left, a card for each thing in the middle, and its options on the right. */
public final class SettingsScreen extends Screen {
	private static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;
	private static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
	private static final float MOST_WIDTH = 440;
	private static final float MOST_HEIGHT = 292;
	/** The largest part of the game's window that it covers. */
	private static final float WIDEST = 0.75F;
	private static final float HIGHEST = 0.84F;
	private static final float PAGES_PART = 0.2F;
	private static final float CARDS_PART = 0.44F;
	private static final float WINDOW_RADIUS = 5;
	private static final float HEADER = 34;
	private static final float PAGE_ROW = 10.5F;
	private static final float CARD_HEIGHT = 26;
	private static final float CARD_GAP = 7;
	private static final float CARD_RADIUS = 5;
	private static final float PADDING = 7;
	private static final float SWITCH_WIDTH = 16;
	private static final float SWITCH_HEIGHT = 9;
	private static final float DOTS_WIDTH = 16;
	private static final float SMALL_LINE = 7.5F;
	private static final float FIELD_HEIGHT = 15;
	private static final float SCROLL_STEP = 22;
	private static final int SWATCHES = 4;
	private static final float SWATCH_ROW = 22;
	private static final int LONGEST_SEARCH = 32;

	/** Something with settings: a whole part of the screen, or one option of the style, the menus or the chat. */
	private record Card(Group group, Option option) {
		String name() {
			return option == null ? group.name : option.name;
		}

		String about() {
			return option == null ? group.about : option.about;
		}

		List<Option> options() {
			return option == null ? group.options() : option instanceof Option.Toggle ? List.of() : List.of(option);
		}

		boolean hasSwitch() {
			return option == null ? group instanceof Element : option instanceof Option.Toggle;
		}

		boolean on() {
			return option == null ? ((Element) group).on : ((Option.Toggle) option).on();
		}

		void flip() {
			if (option == null) {
				Element element = (Element) group;
				element.on = !element.on;
			} else {
				Option.Toggle toggle = (Option.Toggle) option;
				toggle.set(!toggle.on());
				group.changed(toggle);
			}
		}

		void reset() {
			if (option == null) {
				group.reset();
				group.options().forEach(group::changed);
			} else {
				option.reset();
				group.changed(option);
			}
		}

		boolean matches(String search) {
			return Stream.concat(Stream.of(name(), about(), group.name), options().stream().map(part -> part.name)).anyMatch(text -> text.toLowerCase(Locale.ROOT).contains(search));
		}
	}

	private record Page(String heading, String name, List<Card> cards) {}

	/** Somewhere that can be clicked, only inside the part of the screen that scrolls with it. */
	private record Spot(float x, float y, float width, float height, float top, float bottom, IntConsumer click) {
		boolean has(double mouseX, double mouseY) {
			return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height && mouseY >= top && mouseY < bottom;
		}
	}

	private final List<Page> pages = List.of(
			options("Look", "Style", "style"),
			options("Look", "Menus", "menus"),
			options("Look", "Chat", "chat"),
			elements("Screen", "Main", "hotbar", "bars", "crosshair", "messages", "boss"),
			elements("Screen", "Players", "tab", "sidebar", "info"),
			elements("Screen", "Items", "gear", "supplies", "pickups", "effects"),
			elements("Screen", "World", "compass", "target", "keys"));
	private final String version = FabricLoader.getInstance().getModContainer("sanadianhud").map(mod -> "HUD v" + mod.getMetadata().getVersion().getFriendlyString().replaceFirst("\\+.*", "")).orElse("");
	private final Map<String, Smooth> switches = new HashMap<>();
	private final List<Spot> spots = new ArrayList<>();
	private Page page;
	private Card open;
	private String search = "";
	private boolean searching;
	private float pageScroll;
	private float cardScroll;
	private float optionScroll;
	private float pageHeight;
	private float cardHeight;
	private float optionHeight;
	private float clipTop;
	private float clipBottom;
	private Option.Slider dragged;
	private float dragFrom;
	private float dragWidth;
	private Group dragGroup;
	private boolean draggedChanged;
	private double mouseX;
	private double mouseY;
	private float left;
	private float top;
	private float windowWidth;
	private float windowHeight;
	private float pagesWidth;
	private float cardsWidth;
	/** The window has a size of its own, because it would cover everything at a large GUI scale. */
	private float scale;

	public SettingsScreen(Group shown) {
		super(Component.literal("Sanadian HUD"));
		page = pages.stream().filter(page -> page.cards.stream().anyMatch(card -> card.group == shown)).findFirst().orElse(pages.getFirst());
		open = page.cards.stream().filter(card -> card.group == shown).findFirst().orElse(page.cards.getFirst());
	}

	private static Group group(String id) {
		return SanadianHud.groups().stream().filter(group -> group.id.equals(id)).findFirst().orElseThrow();
	}

	private static Page options(String heading, String name, String id) {
		Group group = group(id);
		return new Page(heading, name, group.options().stream().map(option -> new Card(group, option)).toList());
	}

	private static Page elements(String heading, String name, String... ids) {
		return new Page(heading, name, Stream.of(ids).map(id -> new Card(group(id), null)).toList());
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
		int pixels = (int) Math.max(Math.min(2, guiScale), Math.min(minecraft.getWindow().getWidth() * WIDEST / MOST_WIDTH, minecraft.getWindow().getHeight() * HIGHEST / MOST_HEIGHT));
		scale = (float) pixels / guiScale;
		this.mouseX = mouseX / scale;
		this.mouseY = mouseY / scale;
		spots.clear();
		Canvas canvas = new Canvas(graphics);
		canvas.push(0, 0, scale);
		windowWidth = Math.min(width / scale - 12, MOST_WIDTH);
		windowHeight = Math.min(height / scale - 12, MOST_HEIGHT);
		left = Math.round((width / scale - windowWidth) / 2);
		top = Math.round((height / scale - windowHeight) / 2);
		pagesWidth = Math.round(windowWidth * PAGES_PART);
		cardsWidth = Math.round(windowWidth * CARDS_PART);
		float cardsLeft = left + pagesWidth;
		float optionsLeft = cardsLeft + cardsWidth;
		float bottom = top + windowHeight;

		canvas.glow(left, top, windowWidth, windowHeight, WINDOW_RADIUS, 12, 0xA0000000);
		canvas.round(left, top, windowWidth, windowHeight, WINDOW_RADIUS, Style.WINDOW);
		canvas.fill(cardsLeft, top + HEADER, cardsWidth, windowHeight - HEADER, Style.DEEP);
		canvas.fill(left, top + HEADER, windowWidth, 0.7F, Colors.fade(Style.LINE, 0.6F));

		clipTop = top;
		clipBottom = bottom;
		canvas.text(Type.TITLE, "SANADIAN", left + 8.5F, top + 14, Style.TEXT);
		canvas.text(Type.SMALL, version, left + 9, top + 24.5F, 0xFFD0D0D2);
		search(canvas, cardsLeft + 9, top + 8, cardsWidth - 18);

		clipTop = top + HEADER + 1;
		clipBottom = bottom;
		List<Card> cards = cards();
		cardScroll = Math.clamp(cardScroll, 0, Math.max(0, cards.size() * (CARD_HEIGHT + CARD_GAP) + CARD_GAP - (clipBottom - clipTop)));
		graphics.enableScissor((int) left, (int) Math.ceil(clipTop), (int) Math.ceil(left + windowWidth), (int) clipBottom);
		pages(canvas, left + 6);
		cards(canvas, cards, cardsLeft + 6, cardsWidth - 14);
		if (!cards.isEmpty() && !cards.contains(open)) open = cards.getFirst();
		details(canvas, optionsLeft + PADDING + 1, windowWidth - pagesWidth - cardsWidth - 2 * PADDING - 3);
		graphics.disableScissor();
		scrollbar(canvas, optionsLeft - 2, cardScroll, cardHeight);
		scrollbar(canvas, left + windowWidth - 3, optionScroll, optionHeight);
		canvas.pop();
	}

	/** Screen pixels per unit of this window. */
	private float pixels() {
		return minecraft.getWindow().getGuiScale() * scale;
	}

	// The header

	private void search(Canvas canvas, float x, float y, float fieldWidth) {
		add(x, y, fieldWidth, 18, button -> {
			searching = true;
			if (button == RIGHT) search = "";
		});
		canvas.round(x, y, fieldWidth, 18, 5, Style.FIELD);
		float middle = y + 9;
		if (search.isEmpty() && !searching) canvas.text(Type.MEDIUM, "Search...", x + 6.5F, middle, 0xFFE2E2E2);
		else canvas.text(Type.MEDIUM, search + (searching && Util.getMillis() / 500 % 2 == 0 ? "|" : ""), x + 6.5F, middle, Style.TEXT);
		float glass = x + fieldWidth - 13;
		canvas.outline(glass - 4, middle - 5, 8, 8, 4, Math.max(1, Math.round(1.1F * pixels())), Style.TEXT);
		canvas.line(glass + 2.6F, middle + 1.6F, glass + 5.4F, middle + 4.4F, 1.3F, Style.TEXT);
	}

	private List<Card> cards() {
		if (search.isBlank()) return page.cards;
		String wanted = search.strip().toLowerCase(Locale.ROOT);
		return pages.stream().flatMap(page -> page.cards.stream()).filter(card -> card.matches(wanted)).toList();
	}

	// The pages

	private void pages(Canvas canvas, float x) {
		float y = clipTop + 5 - pageScroll;
		float start = y;
		float rowWidth = pagesWidth - 12;
		String heading = null;
		for (Page listed : pages) {
			if (!listed.heading.equals(heading)) {
				if (heading != null) y = divider(canvas, x, y, rowWidth);
				heading = listed.heading;
				canvas.text(Type.MEDIUM, heading, x, y + PAGE_ROW / 2, Style.DIM);
				y += PAGE_ROW;
			}
			y = page(canvas, listed.name, x, y, rowWidth, listed == page && search.isBlank(), () -> {
				page = listed;
				open = listed.cards.getFirst();
				search = "";
				searching = false;
				cardScroll = 0;
				optionScroll = 0;
			});
		}
		y = divider(canvas, x, y, rowWidth);
		canvas.text(Type.MEDIUM, "Other", x, y + PAGE_ROW / 2, Style.DIM);
		y += PAGE_ROW;
		y = page(canvas, "Arrange", x, y, rowWidth, false, () -> minecraft.gui.setScreen(new ArrangeScreen()));
		y = page(canvas, "Reset page", x, y, rowWidth, false, () -> page.cards.forEach(Card::reset));
		y = page(canvas, "Done", x, y, rowWidth, false, this::onClose);
		pageHeight = y - start + 10;
	}

	private float page(Canvas canvas, String name, float x, float y, float rowWidth, boolean chosen, Runnable click) {
		boolean hot = add(x, y, rowWidth, PAGE_ROW, button -> click.run());
		int color = chosen ? canvas.style.accent(0.5F) : hot ? 0xFFFFFFFF : 0xFFE4E4E6;
		canvas.round(x + 0.5F, y + PAGE_ROW / 2 - 1, 2, 2, 1, color);
		canvas.text(Type.BOLD, canvas.fit(Type.BOLD, name, rowWidth - 4), x + 4 + (hot && !chosen ? 1 : 0), y + PAGE_ROW / 2, color);
		return y + PAGE_ROW;
	}

	private static float divider(Canvas canvas, float x, float y, float rowWidth) {
		canvas.fill(x, y + 4.5F, rowWidth, 0.9F, Style.LINE);
		return y + 9.5F;
	}

	// The cards

	private void cards(Canvas canvas, List<Card> cards, float x, float cardWidth) {
		float y = clipTop + CARD_GAP - cardScroll;
		float start = clipTop - cardScroll;
		for (Card card : cards) {
			if (y + CARD_HEIGHT > clipTop && y < clipBottom) card(canvas, card, x, y, cardWidth);
			y += CARD_HEIGHT + CARD_GAP;
		}
		if (cards.isEmpty()) canvas.centered(Type.MEDIUM, "Nothing found", x + cardWidth / 2, y + 12, Style.DIM);
		cardHeight = y - start;
	}

	private void card(Canvas canvas, Card card, float x, float y, float cardWidth) {
		float middle = y + CARD_HEIGHT / 2;
		float dots = x + cardWidth - DOTS_WIDTH;
		float control = card.hasSwitch() ? dots - SWITCH_WIDTH : dots;
		boolean overSwitch = card.hasSwitch() && add(control - 4, y, SWITCH_WIDTH + 5, CARD_HEIGHT, button -> card.flip());
		boolean hot = add(x, y, cardWidth, CARD_HEIGHT, button -> {
			if (button == RIGHT && card.hasSwitch()) card.flip();
			open = card;
			optionScroll = 0;
		});
		boolean on = card.hasSwitch() && card.on();
		canvas.round(x, y, cardWidth, CARD_HEIGHT, CARD_RADIUS, hot ? Style.CARD_HOT : Style.CARD);
		int color = on ? canvas.style.accent(0.5F) : Style.TEXT;
		float nameRoom = control - x - 13;
		if (!card.hasSwitch()) {
			String value = value(card.option);
			canvas.right(Type.SMALL, value, control - 1, middle, Style.DIM);
			nameRoom -= canvas.width(Type.SMALL, value) + 4;
		}
		canvas.text(Type.MEDIUM, canvas.fit(Type.MEDIUM, card.name(), nameRoom), x + 7.5F, middle, color);
		if (card.hasSwitch()) toggle(canvas, card.group.id + "/" + card.name(), on, overSwitch, control, middle);
		int dot = card.equals(open) ? canvas.style.accent(0.5F) : 0xFFF0F0F0;
		for (int i = -1; i <= 1; i++) canvas.round(dots + DOTS_WIDTH / 2 - 0.4F, middle - 0.9F + i * 5, 1.8F, 1.8F, 0.9F, dot);
	}

	private static String value(Option option) {
		return switch (option) {
			case Option.Slider slider -> slider.value() + slider.unit;
			case Option.Choice choice -> choice.chosen();
			case Option.Items items -> String.valueOf(items.ids().size());
			case Option.Toggle toggle -> "";
		};
	}

	/** A line around a pill with a dot that slides to the side. */
	private void toggle(Canvas canvas, String key, boolean on, boolean hot, float x, float middle) {
		float at = switches.computeIfAbsent(key, name -> new Smooth(18)).to(on ? 1 : 0);
		int color = Colors.mix(hot ? 0xFFFFFFFF : 0xFFF0F0F0, canvas.style.accent(0.5F), at);
		float y = middle - SWITCH_HEIGHT / 2;
		canvas.outline(x, y, SWITCH_WIDTH, SWITCH_HEIGHT, SWITCH_HEIGHT / 2, Math.max(1, Math.round(1.1F * pixels())), color);
		canvas.round(x + 2.5F + at * (SWITCH_WIDTH - 9), y + 2.5F, 4, 4, 2, color);
	}

	// The options of the open card

	private void details(Canvas canvas, float x, float detailWidth) {
		float y = clipTop + PADDING - optionScroll;
		float start = clipTop - optionScroll;
		canvas.text(Type.BOLD, canvas.fit(Type.BOLD, open.name(), detailWidth), x, y + 4, Style.TEXT);
		y += 11;
		y = about(canvas, open.about(), x, y, detailWidth) + 5;
		for (Option option : open.options()) {
			canvas.fill(x, y, detailWidth, 0.7F, Colors.fade(Style.LINE, 0.7F));
			y = option(canvas, option, x, y + 6, detailWidth) + 6;
		}
		if (open.option == null && ((Element) open.group).movable()) {
			canvas.fill(x, y, detailWidth, 0.7F, Colors.fade(Style.LINE, 0.7F));
			y += 6;
			button(canvas, "Move or resize", x, y, detailWidth, () -> minecraft.gui.setScreen(new ArrangeScreen()));
			y += FIELD_HEIGHT + 4;
		}
		if (!open.hasSwitch() || !open.options().isEmpty()) {
			button(canvas, "Reset", x, y, detailWidth, open::reset);
			y += FIELD_HEIGHT;
		}
		optionHeight = y - start + PADDING;
	}

	private float about(Canvas canvas, String text, float x, float y, float room) {
		for (String line : canvas.wrap(Type.SMALL, text, room)) {
			canvas.text(Type.SMALL, line, x, y + SMALL_LINE / 2, Style.DIM);
			y += SMALL_LINE;
		}
		return y;
	}

	/** Returns where the next one goes. */
	private float option(Canvas canvas, Option option, float x, float y, float room) {
		boolean alone = open.option != null;
		float middle = y + 4;
		switch (option) {
			case Option.Toggle toggle -> {
				float switchX = x + room - SWITCH_WIDTH;
				boolean hot = add(x, y - 3, room, 14, button -> {
					toggle.set(!toggle.on());
					open.group.changed(toggle);
				});
				canvas.text(Type.MEDIUM, canvas.fit(Type.MEDIUM, toggle.name, room - SWITCH_WIDTH - 4), x, middle, toggle.on() ? canvas.style.accent(0.5F) : Style.TEXT);
				toggle(canvas, open.group.id + "/" + toggle.key, toggle.on(), hot, switchX, middle);
				return about(canvas, toggle.about, x, y + 11, room - SWITCH_WIDTH - 4);
			}
			case Option.Slider slider -> {
				canvas.text(Type.MEDIUM, alone ? "Value" : slider.name, x, middle, Style.TEXT);
				canvas.right(Type.MEDIUM, slider.value() + slider.unit, x + room, middle, canvas.style.accent(0.5F));
				y += 11;
				if (!alone) y = about(canvas, slider.about, x, y, room);
				slider(canvas, slider, x, y + 7, room);
				return y + 13;
			}
			case Option.Choice choice -> {
				if (!alone) {
					canvas.text(Type.MEDIUM, choice.name, x, middle, Style.TEXT);
					y = about(canvas, choice.about, x, y + 11, room) + 2;
				}
				if (choice == SanadianHud.style().theme) return themes(canvas, choice, x, y, room);
				if (alone) return choices(canvas, choice, x, y, room);
				choice(canvas, choice, x, y, room);
				return y + FIELD_HEIGHT;
			}
			case Option.Items list -> {
				canvas.text(Type.MEDIUM, list.name, x, middle, Style.TEXT);
				y = about(canvas, list.about, x, y + 11, room) + 2;
				return items(canvas, list, x, y, room);
			}
		}
	}

	private void slider(Canvas canvas, Option.Slider slider, float x, float middle, float room) {
		boolean hot = add(x - 3, middle - 6, room + 6, 12, button -> {
			dragged = slider;
			dragGroup = open.group;
			dragFrom = x;
			dragWidth = room;
			drag(mouseX);
		}) || dragged == slider;
		float part = (float) (slider.value() - slider.min) / (slider.max - slider.min);
		canvas.bar(x, middle - 1.5F, room, 3, 0, 1, Style.FIELD, Style.FIELD);
		canvas.bar(x, middle - 1.5F, room, 3, 0, part, canvas.style.accent(0), canvas.style.accent(1));
		float knob = hot ? 8 : 7;
		canvas.round(x + part * (room - knob), middle - knob / 2, knob, knob, knob / 2, 0xFFF4F4F4);
	}

	/** One line with arrows. */
	private void choice(Canvas canvas, Option.Choice choice, float x, float y, float room) {
		boolean hot = add(x, y, room, FIELD_HEIGHT, button -> {
			choice.set(choice.index() + (button == RIGHT || mouseX < x + room / 4 ? -1 : 1));
			open.group.changed(choice);
		});
		canvas.round(x, y, room, FIELD_HEIGHT, 4, hot ? 0xFF434343 : Style.FIELD);
		float middle = y + FIELD_HEIGHT / 2;
		canvas.centered(Type.MEDIUM, choice.chosen(), x + room / 2, middle, Style.TEXT);
		canvas.text(Type.BOLD, "‹", x + 6, middle, Style.TEXT);
		canvas.right(Type.BOLD, "›", x + room - 6, middle, Style.TEXT);
	}

	/** Every choice on a line of its own. */
	private float choices(Canvas canvas, Option.Choice choice, float x, float y, float room) {
		for (int i = 0; i < choice.choices.size(); i++) {
			int index = i;
			boolean hot = add(x, y, room, FIELD_HEIGHT, button -> {
				choice.set(index);
				open.group.changed(choice);
			});
			canvas.round(x, y, room, FIELD_HEIGHT, 4, hot ? Style.CARD_HOT : Style.CARD);
			canvas.text(Type.MEDIUM, choice.choices.get(i), x + 6, y + FIELD_HEIGHT / 2, choice.index() == i ? canvas.style.accent(0.5F) : Style.TEXT);
			y += FIELD_HEIGHT + 3;
		}
		return y;
	}

	private float themes(Canvas canvas, Option.Choice choice, float x, float y, float room) {
		float each = (room + 4) / SWATCHES;
		for (int i = 0; i < choice.choices.size(); i++) {
			int index = i;
			String name = choice.choices.get(i);
			float swatchX = x + i % SWATCHES * each;
			float swatchY = y + i / SWATCHES * SWATCH_ROW;
			boolean hot = add(swatchX, swatchY, each - 4, SWATCH_ROW - 2, button -> choice.set(index));
			boolean chosen = choice.index() == i;
			int parts = name.equals("Rainbow") ? 14 : 1;
			for (int part = 0; part < parts; part++) canvas.bar(swatchX, swatchY, each - 4, 9, (float) part / parts, (part + 1F) / parts, Style.accent(name, (float) part / parts), Style.accent(name, (part + 1F) / parts));
			if (chosen || hot) canvas.outline(swatchX - 1.5F, swatchY - 1.5F, each - 1, 12, 6, Math.max(1, Math.round(0.6F * pixels())), chosen ? 0xFFFFFFFF : 0x70FFFFFF);
			canvas.centered(Type.SMALL, canvas.fit(Type.SMALL, name, each - 1), swatchX + (each - 4) / 2, swatchY + 15, chosen ? Style.TEXT : Style.DIM);
		}
		return y + Math.ceilDiv(choice.choices.size(), SWATCHES) * SWATCH_ROW;
	}

	private float items(Canvas canvas, Option.Items list, float x, float y, float room) {
		int perRow = Math.max(1, (int) ((room + 3) / 21));
		for (int i = 0; i < list.ids().size(); i++) {
			int index = i;
			float itemX = x + i % perRow * 21;
			float itemY = y + i / perRow * 21;
			boolean over = add(itemX, itemY, 18, 18, button -> list.ids().remove(index));
			canvas.round(itemX, itemY, 18, 18, 4, over ? Colors.fade(Style.BAD, 0.5F) : Style.CARD);
			Identifier key = Identifier.tryParse(list.ids().get(i));
			if (key != null) canvas.item(new ItemStack(BuiltInRegistries.ITEM.getValue(key)), itemX + 1, itemY + 1);
		}
		y += Math.ceilDiv(list.ids().size(), perRow) * 21;
		ItemStack held = minecraft.player.getMainHandItem();
		String id = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
		if (held.isEmpty() || list.ids().contains(id)) return y;
		button(canvas, "Add the held item", x, y, room, () -> list.ids().add(id));
		return y + FIELD_HEIGHT;
	}

	private void button(Canvas canvas, String text, float x, float y, float buttonWidth, Runnable click) {
		boolean hot = add(x, y, buttonWidth, FIELD_HEIGHT, button -> click.run());
		canvas.round(x, y, buttonWidth, FIELD_HEIGHT, 4, hot ? 0xFF434343 : Style.FIELD);
		canvas.centered(Type.MEDIUM, text, x + buttonWidth / 2, y + FIELD_HEIGHT / 2, Style.TEXT);
	}

	private void scrollbar(Canvas canvas, float x, float scroll, float contentHeight) {
		float room = clipBottom - clipTop;
		if (contentHeight <= room) return;
		float barHeight = Math.max(12, room * room / contentHeight);
		canvas.round(x, clipTop + scroll / (contentHeight - room) * (room - barHeight), 2, barHeight, 1, 0xFF45454A);
	}

	/** Returns whether the mouse is over it. */
	private boolean add(float x, float y, float spotWidth, float spotHeight, IntConsumer click) {
		Spot spot = new Spot(x, y, spotWidth, spotHeight, clipTop, clipBottom, click);
		spots.add(spot);
		return dragged == null && spot.has(mouseX, mouseY);
	}

	// Input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() != LEFT && event.button() != RIGHT) return false;
		mouseX = event.x() / scale;
		mouseY = event.y() / scale;
		searching = false;
		for (Spot spot : List.copyOf(spots)) {
			if (!spot.has(mouseX, mouseY)) continue;
			spot.click.accept(event.button());
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.2F, 0.15F));
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double movedX, double movedY) {
		if (dragged == null) return false;
		drag(event.x() / scale);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragged != null && draggedChanged) dragGroup.changed(dragged);
		dragged = null;
		draggedChanged = false;
		return super.mouseReleased(event);
	}

	private void drag(double x) {
		int before = dragged.value();
		dragged.set((int) Math.round(dragged.min + (x - dragFrom) / dragWidth * (dragged.max - dragged.min)));
		draggedChanged |= before != dragged.value();
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		float room = windowHeight - HEADER - 1;
		float step = (float) scrollY * SCROLL_STEP;
		if (x / scale < left + pagesWidth) pageScroll = Math.clamp(pageScroll - step, 0F, Math.max(0, pageHeight - room));
		else if (x / scale < left + pagesWidth + cardsWidth) cardScroll = Math.clamp(cardScroll - step, 0F, Math.max(0, cardHeight - room));
		else optionScroll = Math.clamp(optionScroll - step, 0F, Math.max(0, optionHeight - room));
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!searching || search.length() >= LONGEST_SEARCH || !event.isAllowedChatCharacter()) return false;
		search += event.codepointAsString();
		cardScroll = 0;
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (searching) {
			switch (event.key()) {
				case InputConstants.KEY_BACKSPACE -> search = event.hasControlDown() || search.isEmpty() ? "" : search.substring(0, search.offsetByCodePoints(search.length(), -1));
				case InputConstants.KEY_ESCAPE -> {
					search = "";
					searching = false;
				}
				case InputConstants.KEY_RETURN -> searching = false;
				default -> {}
			}
			return true;
		}
		if (event.key() == InputConstants.KEY_F && event.hasControlDown()) return searching = true;
		if (SanadianHud.isSettingsKey(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void removed() {
		SanadianHud.save();
	}
}
