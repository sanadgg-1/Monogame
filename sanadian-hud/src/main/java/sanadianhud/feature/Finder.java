package sanadianhud.feature;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Util;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import sanadianhud.Canvas;
import sanadianhud.Style;

/** A search field above an open chest. What does not match goes dark. */
public final class Finder extends Feature {
	private static final int LONGEST = 40;
	private static final int WIDTH = 120;
	private static final int HEIGHT = 16;
	private static final int DARK = 0xC8101012;

	private boolean shown;
	private boolean typing;
	private String search = "";

	Finder() {
		super("finder", "Find items", "Press Ctrl and F in a chest and type. It looks at names, enchantments and inside shulker boxes", true);
	}

	@Override
	void register() {
		ScreenEvents.AFTER_INIT.register((client, opened, width, height) -> {
			if (!Containers.isUsual(opened)) return;
			AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) opened;
			ScreenEvents.afterForeground(screen).register((drawn, graphics, mouseX, mouseY, delta) -> run(() -> draw(screen, graphics)));
			ScreenEvents.remove(screen).register(removed -> close());
			ScreenMouseEvents.allowMouseClick(screen).register((clicked, event) -> !test(() -> click(screen, event)));
			ScreenKeyboardEvents.allowKeyPress(screen).register((pressed, event) -> !test(() -> press(screen, event)));
			ScreenKeyboardEvents.allowCharType(screen).register((typed, event) -> !test(() -> type(event)));
		});
	}

	void open() {
		shown = true;
		typing = true;
	}

	private void close() {
		shown = false;
		typing = false;
		search = "";
	}

	boolean isTyping() {
		return typing;
	}

	private static int left(AbstractContainerScreen<?> screen) {
		return screen.leftPos + (screen.imageWidth - WIDTH) / 2;
	}

	/** Above the container, or over its title when there is no room. */
	private static int top(AbstractContainerScreen<?> screen) {
		return Math.max(2, screen.topPos - HEIGHT - 3);
	}

	private boolean click(AbstractContainerScreen<?> screen, MouseButtonEvent event) {
		if (!shown) return false;
		typing = event.x() >= left(screen) && event.x() < left(screen) + WIDTH && event.y() >= top(screen) && event.y() < top(screen) + HEIGHT;
		if (typing && event.button() == InputConstants.MOUSE_BUTTON_RIGHT) search = "";
		return typing;
	}

	private boolean press(AbstractContainerScreen<?> screen, KeyEvent event) {
		if (event.key() == InputConstants.KEY_F && event.hasControlDown() && !Containers.isTyping(screen)) {
			open();
			return true;
		}
		if (!typing) return false;
		switch (event.key()) {
			case InputConstants.KEY_ESCAPE -> close();
			case InputConstants.KEY_RETURN -> typing = false;
			case InputConstants.KEY_BACKSPACE -> search = event.hasControlDown() || search.isEmpty() ? "" : search.substring(0, search.offsetByCodePoints(search.length(), -1));
			default -> {}
		}
		return true;
	}

	private boolean type(CharacterEvent event) {
		if (!typing) return false;
		if (search.length() < LONGEST && event.isAllowedChatCharacter()) search += event.codepointAsString();
		return true;
	}

	private void draw(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
		if (!shown) return;
		Canvas canvas = new Canvas(graphics);
		String wanted = search.strip().toLowerCase(Locale.ROOT);
		int found = 0;
		if (!wanted.isEmpty()) {
			List<Slot> slots = screen.getMenu().slots.stream().filter(slot -> slot.isActive() && slot.hasItem()).toList();
			for (Slot slot : slots) {
				if (matches(slot.getItem(), wanted)) found += slot.getItem().getCount();
				else graphics.fill(screen.leftPos + slot.x, screen.topPos + slot.y, screen.leftPos + slot.x + 16, screen.topPos + slot.y + 16, DARK);
			}
		}
		int x = left(screen);
		int y = top(screen);
		float middle = y + HEIGHT / 2F;
		canvas.round(x, y, WIDTH, HEIGHT, 5, Style.WINDOW);
		canvas.outline(x, y, WIDTH, HEIGHT, 5, Math.max(1, Math.round(canvas.pixels() * 0.6F)), typing ? canvas.style.accent(0.5F) : Style.LINE);
		String count = wanted.isEmpty() ? "" : found == 0 ? "none" : String.valueOf(found);
		float room = WIDTH - 16 - canvas.width(Canvas.Type.SMALL, count);
		boolean blink = typing && Util.getMillis() / 500 % 2 == 0;
		if (search.isEmpty() && !typing) canvas.text(Canvas.Type.MEDIUM, "Find an item", x + 6, middle, Style.DIM);
		else canvas.text(Canvas.Type.MEDIUM, tail(canvas, search, room) + (blink ? "|" : ""), x + 6, middle, Style.TEXT);
		canvas.right(Canvas.Type.SMALL, count, x + WIDTH - 6, middle, found == 0 ? Style.BAD : Style.DIM);
	}

	/** The end of a text that is too long. */
	private static String tail(Canvas canvas, String text, float room) {
		while (!text.isEmpty() && canvas.width(Canvas.Type.MEDIUM, text) > room) text = text.substring(1);
		return text;
	}

	/** Whether every word is in the name or the enchantments of an item, or of one inside it. */
	static boolean matches(ItemStack stack, String wanted) {
		String about = String.join(" ", names(stack).toList()).toLowerCase(Locale.ROOT);
		if (Stream.of(wanted.split(" +")).allMatch(about::contains)) return true;
		return stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).itemCopies().anyMatch(inside -> !inside.isEmpty() && matches(inside, wanted));
	}

	private static Stream<String> names(ItemStack stack) {
		Stream<String> own = Stream.of(stack.getHoverName().getString(), BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().replace('_', ' '));
		Stream<ItemEnchantments> enchantments = Stream.of(stack.getEnchantments(), stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY));
		return Stream.concat(own, enchantments.flatMap(all -> all.entrySet().stream()).map(entry -> Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString()));
	}
}
