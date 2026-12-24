package kittracker.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import kittracker.Place;
import kittracker.Things;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** One container: its contents, name and settings. */
final class PlaceScreen extends TrackerScreen {
	private static final int CELL = 18;

	private final Place place;
	private final String where;
	private final String search;
	private final List<ItemStack> items;

	PlaceScreen(Place place, String where, String search) {
		super("Container");
		this.place = place;
		this.where = where;
		this.search = search.toLowerCase(Locale.ROOT).trim();
		items = Things.merge(place.items().stream().flatMap(PlaceScreen::withContents));
	}

	private static Stream<ItemStack> withContents(ItemStack stack) {
		return Stream.concat(Stream.of(stack), Things.inside(stack).flatMap(PlaceScreen::withContents));
	}

	@Override
	protected void init() {
		super.init();
		listTop = 66;
		EditBox name = addRenderableWidget(new EditBox(font, left, 28, Math.min(180, panelWidth), 18, Component.literal("Name")));
		name.setMaxLength(40);
		name.setHint(Component.literal("Give it a name"));
		name.setValue(place.name);
		name.setResponder(text -> {
			place.name = text;
			tracker.storage().changed(place);
		});
		footer(button(0, 0, 0, "Counts for kits: " + (place.counted ? "yes" : "no"), "Turn off for chests that are not yours to use", () -> {
			place.counted = !place.counted;
			tracker.storage().changed(place);
			rebuildWidgets();
		}), button(0, 0, 0, "Forget", "Remove it from this list. Opening it again brings it back.", () -> {
			tracker.storage().forget(place);
			minecraft.gui.setScreen(new StorageScreen());
		}), button(0, 0, 0, "Back", null, () -> minecraft.gui.setScreen(new StorageScreen())));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		text(graphics, where + ", opened " + Text.ago(place.seen), left, 52, panelWidth, GREY);
		if (items.isEmpty()) message(graphics, "It was empty.");
		int columns = (panelWidth - 6) / CELL;
		list(graphics, (items.size() + columns - 1) / columns, CELL, mouseX, mouseY, (g, row, y, hovered) -> {
			for (int i = row * columns; i < Math.min(items.size(), (row + 1) * columns); i++) {
				ItemStack stack = items.get(i);
				int x = left + (i % columns) * CELL;
				if (!search.isEmpty() && StorageScreen.matches(stack, search)) g.fill(x, y, x + CELL - 1, y + CELL - 1, 0x8055AA55);
				g.item(stack, x + 1, y);
				String count = stack.getCount() < 1000 ? String.valueOf(stack.getCount()) : stack.getCount() / 1000 + "k";
				if (stack.getCount() > 1) g.itemDecorations(font, stack, x + 1, y, count);
				if (hovered && mouseX >= x && mouseX < x + CELL) {
					List<Component> text = new ArrayList<>(getTooltipFromItem(minecraft, stack));
					if (stack.getCount() > 1) text.add(Text.grey(Text.number(stack.getCount()) + " in total"));
					tooltip(text);
				}
			}
		});
	}
}
