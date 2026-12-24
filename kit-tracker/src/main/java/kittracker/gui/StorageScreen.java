package kittracker.gui;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import kittracker.Place;
import kittracker.Settings;
import kittracker.Things;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Every remembered container, searchable by what is inside. */
public final class StorageScreen extends TrackerScreen {
	private static final int ROW_HEIGHT = 24;
	/** Kept while switching between pages. */
	private static String search = "";

	private record Row(Place place, int found) {}

	private List<Row> rows = List.of();
	private int ticks;

	public StorageScreen() {
		super("Storage");
	}

	@Override
	protected void init() {
		super.init();
		listTop = 52;
		EditBox box = addRenderableWidget(new EditBox(font, left, 28, panelWidth, 18, Component.literal("Search")));
		box.setHint(Component.literal("Search for an item or a name"));
		box.setValue(search);
		box.setResponder(text -> {
			search = text;
			scrollToTop();
			findRows();
		});
		Settings settings = tracker.settings();
		footer(button(0, 0, 0, "Remember new chests: " + (settings.rememberNew ? "on" : "off"), "Off: only update chests that are already in this list", () -> {
			settings.rememberNew = !settings.rememberNew;
			tracker.changed();
			rebuildWidgets();
		}), button(0, 0, 0, "Count inventory: " + (settings.countInventory ? "on" : "off"), "Whether what you carry counts towards kits. Armor you wear never counts.", () -> {
			settings.countInventory = !settings.countInventory;
			tracker.changed();
			rebuildWidgets();
		}));
		findRows();
	}

	@Override
	public void tick() {
		super.tick();
		if (++ticks % 20 == 0 && tracker.storage() != null) findRows();
	}

	private void findRows() {
		String text = search.toLowerCase(Locale.ROOT).trim();
		rows = tracker.storage().places().stream()
				.map(place -> new Row(place, count(place.items().stream(), text)))
				.filter(row -> row.found() > 0 || row.place().displayName().toLowerCase(Locale.ROOT).contains(text))
				.sorted(text.isEmpty() ? Comparator.comparingDouble(row -> distance(row.place())) : Comparator.comparingInt((Row row) -> -row.found()).thenComparing(row -> distance(row.place())))
				.toList();
	}

	static boolean matches(ItemStack stack, String text) {
		return title(stack).toLowerCase(Locale.ROOT).contains(text);
	}

	private static String title(ItemStack stack) {
		return Things.of(stack) instanceof kittracker.plan.Thing.Plain(String key)
				? Things.name(key, kittracker.KitTracker.tracker().registries()) + " " + stack.getHoverName().getString() : stack.getHoverName().getString();
	}

	private static int count(Stream<ItemStack> stacks, String text) {
		return stacks.mapToInt(stack -> (matches(stack, text) ? stack.getCount() : 0) + count(Things.inside(stack), text)).sum();
	}

	private double distance(Place place) {
		if (place.isEnderChest()) return -1;
		if (!place.dimension.equals(minecraft.level.dimension().identifier().toString())) return Double.MAX_VALUE;
		return Math.sqrt(minecraft.player.blockPosition().distSqr(place.pos));
	}

	private void lightUp(Place place) {
		String text = search.toLowerCase(Locale.ROOT).trim();
		if (text.isEmpty()) {
			minecraft.gui.setScreen(null);
			tracker.highlights().show(place);
		} else {
			lightUp(search.trim(), stack -> matches(stack, text), offer -> false);
		}
	}

	/** Coordinates, dimension and distance. */
	String where(Place place) {
		if (place.isEnderChest()) return "the same everywhere";
		BlockPos pos = place.pos;
		double distance = distance(place);
		String dimension = place.dimension.substring(place.dimension.indexOf(':') + 1).replace('_', ' ');
		return pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + (distance == Double.MAX_VALUE ? " in " + dimension : ", " + Text.number(distance) + " blocks away");
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (rows.isEmpty()) {
			if (search.isBlank()) message(graphics, "Nothing here yet.", "Open a chest, barrel, shulker box or ender chest", "and it shows up here with what is inside.");
			else message(graphics, "No chest you opened has that.");
			return;
		}
		list(graphics, rows.size(), ROW_HEIGHT, mouseX, mouseY, (g, index, y, hovered) -> {
			Place place = rows.get(index).place();
			g.item(new ItemStack(place.block), left + 3, y + 3);
			String count = search.isBlank() ? Text.count(rows.get(index).found(), "item") : Text.number(rows.get(index).found()) + " found";
			int right = left + panelWidth - 10;
			text(g, place.displayName(), left + 24, y + 3, panelWidth - 44 - font.width(count), place.counted ? WHITE : GREY);
			text(g, where(place), left + 24, y + 13, panelWidth - 120, GREY);
			rightText(g, count, right, y + 3, WHITE);
			String state = place.notFound ? "not visible here" : !place.counted ? "not counted" : Text.ago(place.seen);
			rightText(g, state, right, y + 13, place.notFound ? RED : GREY);
			if (hovered && place.notFound) {
				tooltip(List.of(Component.literal("You are near it, but it does not show."), Text.grey("Some servers hide buried chests until you uncover them."),
						Text.grey("If it is really gone, click and choose Forget.")));
			} else if (hovered) {
				tooltip(List.of(Text.grey("Click to see what is inside"), Text.colored(search.isBlank() ? "Right-click to light it up" : "Right-click to light up every chest with it", ChatFormatting.YELLOW)));
			}
			zone(left, y, panelWidth - 6, ROW_HEIGHT, click -> {
				if (isRightClick(click)) lightUp(place);
				else minecraft.gui.setScreen(new PlaceScreen(place, where(place), search));
			});
		});
	}
}
