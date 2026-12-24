package sanadianhud.feature;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import sanadianhud.Canvas;
import sanadianhud.Option;
import sanadianhud.Style;

/** Sorts chests and the inventory, and moves many stacks at once. */
public final class Sorting extends Feature {
	private static final int BUTTON = 10;
	private static final int GAP = 1;
	private static final int ABOVE_SLOTS = 12;
	private static final int PICTURE_EDGE = 7;
	private static final int CLICK_LEFT = 0;

	private enum Action {
		SORT("Sort"), SORT_OWN("Sort your inventory"), TAKE_ALL("Take everything"), TAKE_MATCHING("Take what you already carry"), STORE_ALL("Store your whole inventory"), STORE_MATCHING("Store what is already in here"), FIND("Find an item");

		private final String about;

		Action(String about) {
			this.about = about;
		}
	}

	private record Button(Action action, int x, int y) {
		boolean has(double mouseX, double mouseY) {
			return mouseX >= x && mouseX < x + BUTTON && mouseY >= y && mouseY < y + BUTTON;
		}
	}

	/** What counts as the same when it is stored: a worn pickaxe is still a pickaxe, but another potion is something else. */
	private record Kind(Item item, Object potion, Object enchantments) {
		static Kind of(ItemStack stack) {
			return new Kind(stack.getItem(), stack.get(DataComponents.POTION_CONTENTS), stack.get(DataComponents.STORED_ENCHANTMENTS));
		}
	}

	private final Option.Choice order = choice("order", "Order", "Kind is the order of the creative inventory, so wood is next to wood and tools next to tools", "Kind", "Kind", "Name", "Amount");
	private final Option.Toggle buttons = toggle("buttons", "Buttons", "Small buttons above the slots: sort, move everything, move what matches, and find", true);
	private final Option.Toggle middle = toggle("middle", "Middle click", "Click the mouse wheel on a chest or on your inventory to sort it", true);
	private final Option.Toggle drag = toggle("drag", "Shift and drag", "Hold Shift and the left button and swipe over stacks to move them all", true);
	private final Option.Toggle hotbar = toggle("hotbar", "Move the hotbar too", "Storing takes items from your hotbar as well", false);
	private final Option.Slider speed = slider("speed", "Clicks per tick", "Lower it if a server complains about clicking too fast", 1, 40, 15, "");

	private final KeyMapping key;
	private final Locks locks;
	private final Finder finder;
	private final Clicks clicks = new Clicks();
	private Slot lastDragged;
	private boolean dragging;

	Sorting(KeyMapping key, Locks locks, Finder finder) {
		super("sorting", "Sort and move", "Sorts chests and your inventory with R, and moves many stacks at once", true);
		this.key = key;
		this.locks = locks;
		this.finder = finder;
	}

	@Override
	void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> run(() -> clicks.tick(speed.value())));
		ScreenEvents.AFTER_INIT.register((client, opened, width, height) -> {
			if (!Containers.isUsual(opened)) return;
			AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) opened;
			ScreenEvents.afterForeground(screen).register((drawn, graphics, mouseX, mouseY, delta) -> run(() -> draw(screen, graphics, mouseX, mouseY)));
			ScreenMouseEvents.allowMouseClick(screen).register((clicked, event) -> !test(() -> click(screen, event)));
			ScreenMouseEvents.allowMouseDrag(screen).register((dragged, event, x, y) -> !test(() -> drag(screen, event)));
			ScreenKeyboardEvents.allowKeyPress(screen).register((pressed, event) -> !test(() -> {
				if (!key.matches(event) || Containers.isTyping(screen) || finder.isTyping()) return false;
				sort(screen, screen.hoveredSlot);
				return true;
			}));
		});
	}

	boolean busy() {
		return clicks.busy();
	}

	// Input

	private boolean click(AbstractContainerScreen<?> screen, MouseButtonEvent event) {
		if (clicks.busy()) return true;
		lastDragged = null;
		dragging = event.button() == InputConstants.MOUSE_BUTTON_LEFT && event.hasShiftDown() && screen.getMenu().getCarried().isEmpty();
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (Button button : buttons(screen)) {
				if (!button.has(event.x(), event.y())) continue;
				client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.2F, 0.15F));
				act(screen, button.action);
				return true;
			}
		}
		Slot slot = screen.getHoveredSlot(event.x(), event.y());
		if (dragging) lastDragged = slot;
		if (event.button() == InputConstants.MOUSE_BUTTON_MIDDLE && middle.on() && slot != null && !client.player.hasInfiniteMaterials()) {
			sort(screen, slot);
			return true;
		}
		return false;
	}

	private boolean drag(AbstractContainerScreen<?> screen, MouseButtonEvent event) {
		if (!dragging || !drag.on() || !event.hasShiftDown() || !screen.getMenu().getCarried().isEmpty()) return false;
		Slot slot = screen.getHoveredSlot(event.x(), event.y());
		if (slot == null || slot == lastDragged) return false;
		lastDragged = slot;
		if (slot.hasItem()) screen.slotClicked(slot, slot.index, CLICK_LEFT, ContainerInput.QUICK_MOVE);
		return true;
	}

	// The buttons

	private List<Button> buttons(AbstractContainerScreen<?> screen) {
		List<Button> shown = new ArrayList<>();
		if (!buttons.on()) return shown;
		List<Slot> stored = Containers.stored(screen);
		boolean find = finder.on;
		if (!stored.isEmpty()) {
			row(shown, screen, stored, find ? List.of(Action.SORT, Action.TAKE_ALL, Action.TAKE_MATCHING, Action.FIND) : List.of(Action.SORT, Action.TAKE_ALL, Action.TAKE_MATCHING));
			row(shown, screen, Containers.own(screen, false), List.of(Action.SORT_OWN, Action.STORE_ALL, Action.STORE_MATCHING));
		} else {
			row(shown, screen, Containers.own(screen, false), find ? List.of(Action.SORT_OWN, Action.FIND) : List.of(Action.SORT_OWN));
		}
		return shown;
	}

	private static void row(List<Button> shown, AbstractContainerScreen<?> screen, List<Slot> slots, List<Action> actions) {
		if (slots.isEmpty()) return;
		int x = screen.leftPos + screen.imageWidth - PICTURE_EDGE - BUTTON;
		int y = screen.topPos + slots.getFirst().y - ABOVE_SLOTS;
		for (Action action : actions) {
			shown.add(new Button(action, x, y));
			x -= BUTTON + GAP;
		}
	}

	private void draw(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		Canvas canvas = new Canvas(graphics);
		for (Button button : buttons(screen)) {
			boolean hot = button.has(mouseX, mouseY);
			canvas.round(button.x, button.y, BUTTON, BUTTON, 3, hot ? canvas.style.accent(0.5F) : Style.FIELD);
			icon(canvas, button.action, button.x, button.y, Style.TEXT);
			if (hot && screen.getMenu().getCarried().isEmpty()) graphics.setTooltipForNextFrame(Component.literal(button.action.about), mouseX, mouseY);
		}
	}

	private static void icon(Canvas canvas, Action action, float x, float y, int color) {
		switch (action) {
			case SORT, SORT_OWN -> {
				canvas.fill(x + 2, y + 2.5F, 6, 1, color);
				canvas.fill(x + 2, y + 4.5F, 4.5F, 1, color);
				canvas.fill(x + 2, y + 6.5F, 3, 1, color);
			}
			case TAKE_ALL, TAKE_MATCHING, STORE_ALL, STORE_MATCHING -> {
				boolean down = action == Action.TAKE_ALL || action == Action.TAKE_MATCHING;
				boolean all = action == Action.TAKE_ALL || action == Action.STORE_ALL;
				float tip = y + (down ? 7.6F : 2.4F);
				float back = down ? -2.4F : 2.4F;
				canvas.line(x + 5, tip, x + 5, y + (down ? 4 : 6), 1, color);
				canvas.line(x + 5, tip, x + 2.6F, tip + back, 1, color);
				canvas.line(x + 5, tip, x + 7.4F, tip + back, 1, color);
				float line = y + (down ? 1.8F : 7.4F);
				// A whole line for everything, two dots for what matches.
				if (all) {
					canvas.fill(x + 2, line, 6, 0.9F, color);
				} else {
					canvas.fill(x + 2, line, 1.6F, 0.9F, color);
					canvas.fill(x + 6.4F, line, 1.6F, 0.9F, color);
				}
			}
			case FIND -> {
				canvas.outline(x + 2, y + 2, 4.6F, 4.6F, 2.3F, Math.max(1, Math.round(canvas.pixels() * 0.8F)), color);
				canvas.line(x + 6, y + 6, x + 7.8F, y + 7.8F, 1, color);
			}
		}
	}

	// What they do

	private void act(AbstractContainerScreen<?> screen, Action action) {
		switch (action) {
			case SORT -> sort(Containers.stored(screen));
			case SORT_OWN -> sort(Containers.own(screen, false));
			case TAKE_ALL -> move(Containers.stored(screen), null);
			case TAKE_MATCHING -> move(Containers.stored(screen), Containers.own(screen, true));
			case STORE_ALL -> move(Containers.own(screen, hotbar.on()), null);
			case STORE_MATCHING -> move(Containers.own(screen, hotbar.on()), Containers.stored(screen));
			case FIND -> finder.open();
		}
	}

	/** Sorts the part that the mouse is on, or else what is stored in the container. */
	private void sort(AbstractContainerScreen<?> screen, Slot hovered) {
		List<Slot> stored = Containers.stored(screen);
		sort(stored.isEmpty() || hovered != null && Containers.isOwn(hovered) ? Containers.own(screen, false) : stored);
	}

	private void sort(List<Slot> slots) {
		if (!client.player.containerMenu.getCarried().isEmpty()) return;
		List<Slot> free = slots.stream().filter(slot -> !locks.isLocked(slot)).toList();
		Sorter sorter = new Sorter(client.player.containerMenu, free, Sorter.order(order.chosen(), free));
		clicks.start(() -> {
			Slot next = sorter.next();
			if (next != null) clicks.click(next, CLICK_LEFT, ContainerInput.PICKUP);
			return next != null;
		});
	}

	/**
	 * Moves stacks to the other side.
	 *
	 * @param like only what is also in these slots, or null for everything
	 */
	private void move(List<Slot> from, List<Slot> like) {
		if (!client.player.containerMenu.getCarried().isEmpty()) return;
		Set<Kind> wanted = new HashSet<>();
		if (like != null) like.stream().filter(Slot::hasItem).forEach(slot -> wanted.add(Kind.of(slot.getItem())));
		Set<Kind> noRoom = new HashSet<>();
		Iterator<Slot> rest = from.stream().filter(slot -> !locks.isLocked(slot)).iterator();
		clicks.start(() -> {
			while (rest.hasNext()) {
				Slot slot = rest.next();
				Kind kind = Kind.of(slot.getItem());
				if (!slot.hasItem() || like != null && !wanted.contains(kind) || noRoom.contains(kind)) continue;
				int before = slot.getItem().getCount();
				clicks.click(slot, CLICK_LEFT, ContainerInput.QUICK_MOVE);
				if (slot.getItem().getCount() == before) noRoom.add(kind);
				return true;
			}
			return false;
		});
	}
}
