package kitautopilot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import kittracker.Things;
import kittracker.gui.TrackerScreen;
import kittracker.plan.Keys;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.EnchantmentTags;

/** Picks the book the Librarian Roller looks for. */
final class PickBookScreen extends TrackerScreen {
	private static final int ROW_HEIGHT = 20;

	private EditBox search;
	/** Planner keys. The empty one means whatever the plan needs. */
	private List<String> books = List.of();

	PickBookScreen() {
		super("Pick a book");
	}

	@Override
	protected void init() {
		super.init();
		listTop = 54;
		search = addRenderableWidget(new EditBox(font, left + 1, 32, panelWidth - 2, 16, Component.literal("Search")));
		search.setHint(Component.literal("Search for a book"));
		books = new ArrayList<>(List.of(""));
		// The highest level only, because lower ones are never worth keeping a librarian for.
		tracker.registries().lookupOrThrow(Registries.ENCHANTMENT).get(EnchantmentTags.TRADEABLE).ifPresent(tradeable -> tradeable.stream()
				.filter(enchantment -> !enchantment.is(EnchantmentTags.CURSE))
				.sorted(Comparator.comparing(enchantment -> enchantment.value().description().getString()))
				.forEach(enchantment -> books.add(Keys.book(enchantment.getRegisteredName(), enchantment.value().getMaxLevel()))));
		footer(button(0, 0, 0, "Back", null, () -> minecraft.gui.setScreen(new AutopilotScreen())));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		String wanted = search.getValue().toLowerCase(Locale.ROOT);
		List<String> shown = books.stream().filter(book -> name(book).toLowerCase(Locale.ROOT).contains(wanted)).toList();
		if (shown.isEmpty()) message(graphics, "No librarian sells that");
		list(graphics, shown.size(), ROW_HEIGHT, mouseX, mouseY, (g, index, y, hovered) -> {
			String book = shown.get(index);
			g.item(Things.icon(book.isEmpty() ? "minecraft:lectern" : book, tracker.registries()), left + 3, y + 1);
			g.text(font, name(book), left + 24, y + 6, book.equals(KitAutopilot.config().rollFor) ? GREEN : WHITE);
			zone(left, y, panelWidth - 8, ROW_HEIGHT, click -> {
				KitAutopilot.config().rollFor = book;
				KitAutopilot.config().save();
				minecraft.gui.setScreen(new AutopilotScreen());
			});
		});
	}

	private static String name(String book) {
		return book.isEmpty() ? "Whatever your plan needs" : KitAutopilot.name(book);
	}
}
