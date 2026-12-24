package kittracker.gui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import kittracker.GodSet;
import kittracker.Kit;
import kittracker.Things;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;

/** Search for items to add to the kit. */
final class PickItemScreen extends TrackerScreen {
	private static final int CELL = 18;

	private record Entry(ItemStack stack, String name) {}

	private final List<Entry> all = new ArrayList<>();
	private List<Entry> shown = List.of();
	private String search = "";

	PickItemScreen() {
		super("Add items");
	}

	@Override
	protected void init() {
		super.init();
		listTop = 52;
		if (all.isEmpty()) {
			CreativeModeTabs.tryRebuildTabContents(minecraft.player.connection.enabledFeatures(), false, tracker.registries());
			Collection<ItemStack> items = CreativeModeTabs.searchTab().getDisplayItems();
			for (ItemStack stack : items) {
				String name = Things.wanted(stack) instanceof kittracker.plan.Thing.Plain(String key) ? Things.name(key, tracker.registries()) : stack.getHoverName().getString();
				all.add(new Entry(stack, name.toLowerCase(Locale.ROOT)));
			}
		}
		EditBox box = addRenderableWidget(new EditBox(font, left, 28, panelWidth, 18, Component.literal("Search")));
		box.setHint(Component.literal("Search, for example: strength splash"));
		box.setValue(search);
		box.setResponder(this::search);
		setInitialFocus(box);
		search(search);
		footer(button(0, 0, 0, "Diamond god set", "Add maxed diamond armor and tools", () -> addGodSet("diamond")),
				button(0, 0, 0, "Netherite god set", "Add maxed netherite armor and tools", () -> addGodSet("netherite")),
				button(0, 0, 0, "Done", null, () -> minecraft.gui.setScreen(new KitScreen())));
	}

	private void search(String text) {
		search = text;
		List<String> words = List.of(text.toLowerCase(Locale.ROOT).trim().split("\\s+"));
		shown = all.stream().filter(entry -> words.stream().allMatch(entry.name()::contains)).toList();
		scrollToTop();
	}

	private void addGodSet(String material) {
		GodSet.pieces(material, tracker.registries()).forEach(piece -> tracker.kit().add(piece, 1));
		tracker.changed();
		minecraft.gui.setScreen(new KitScreen());
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int columns = (panelWidth - 6) / CELL;
		int rows = (shown.size() + columns - 1) / columns;
		if (rows == 0) message(graphics, "Nothing found.");
		Kit kit = tracker.kit();
		list(graphics, rows, CELL, mouseX, mouseY, (g, row, y, hovered) -> {
			for (int i = row * columns; i < Math.min(shown.size(), (row + 1) * columns); i++) {
				ItemStack stack = shown.get(i).stack();
				int x = left + (i % columns) * CELL;
				int count = kit.count(stack);
				if (count > 0) g.fill(x, y, x + CELL - 1, y + CELL - 1, 0x8055AA55);
				g.item(stack, x + 1, y);
				if (count > 0) g.itemDecorations(font, stack, x + 1, y, String.valueOf(count));
				if (hovered && mouseX >= x && mouseX < x + CELL) {
					List<Component> text = new ArrayList<>(getTooltipFromItem(minecraft, stack));
					text.add(Text.grey("Click: add one. Shift: a stack. Right-click: take away."));
					tooltip(text);
				}
				zone(x, y, CELL, CELL, click -> add(stack, click));
			}
		});
	}

	private void add(ItemStack stack, MouseButtonEvent click) {
		int amount = click.hasShiftDown() ? stack.getMaxStackSize() : 1;
		tracker.kit().add(stack, click.button() == InputConstants.MOUSE_BUTTON_RIGHT ? -amount : amount);
		tracker.changed();
	}
}
