package kittracker.gui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import kittracker.Offer;
import kittracker.Settings;
import kittracker.Trader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Every villager the player has traded with, searchable by what it trades. */
public final class VillagersScreen extends TrackerScreen {
	private static final int ROW_HEIGHT = 24;
	private static final Map<String, Item> WORKSTATIONS = Map.ofEntries(Map.entry("armorer", Items.BLAST_FURNACE), Map.entry("butcher", Items.SMOKER),
			Map.entry("cartographer", Items.CARTOGRAPHY_TABLE), Map.entry("cleric", Items.BREWING_STAND), Map.entry("farmer", Items.COMPOSTER),
			Map.entry("fisherman", Items.BARREL), Map.entry("fletcher", Items.FLETCHING_TABLE), Map.entry("leatherworker", Items.CAULDRON),
			Map.entry("librarian", Items.LECTERN), Map.entry("mason", Items.STONECUTTER), Map.entry("shepherd", Items.LOOM),
			Map.entry("toolsmith", Items.SMITHING_TABLE), Map.entry("weaponsmith", Items.GRINDSTONE));
	/** Kept while switching between pages. */
	private static String search = "";

	/** @param shown trades to show in the row, best first */
	private record Row(Trader trader, List<Offer> shown, int wanted) {}

	private List<Row> rows = List.of();
	private int ticks;

	public VillagersScreen() {
		super("Villagers");
	}

	@Override
	protected void init() {
		super.init();
		listTop = 52;
		EditBox box = addRenderableWidget(new EditBox(font, left, 28, panelWidth, 18, Component.literal("Search")));
		box.setHint(Component.literal("Search for a trade, such as mending"));
		box.setValue(search);
		box.setResponder(text -> {
			search = text;
			scrollToTop();
			findRows();
		});
		Settings settings = tracker.settings();
		footer(button(0, 0, 0, "Trades above heads: " + (settings.labels ? "on" : "off"), "Shows the best trade above each villager you know, and all of them for the one you point at", () -> {
			settings.labels = !settings.labels;
			tracker.changed();
			rebuildWidgets();
		}));
		findRows();
	}

	@Override
	public void tick() {
		super.tick();
		if (++ticks % 20 == 0 && tracker.traders() != null) findRows();
	}

	private void findRows() {
		String text = search.toLowerCase(Locale.ROOT).trim();
		List<Row> found = new ArrayList<>();
		for (Trader trader : tracker.traders().all()) {
			List<Offer> matching = trader.offers.stream().filter(offer -> TradeRow.text(offer).toLowerCase(Locale.ROOT).contains(text)).toList();
			if (matching.isEmpty() && !trader.displayName().toLowerCase(Locale.ROOT).contains(text)) continue;
			List<Offer> shown = new ArrayList<>(text.isEmpty() || matching.isEmpty() ? trader.offers.reversed() : matching);
			shown.sort(Comparator.comparing(offer -> tracker.timesWanted(offer) == 0));
			found.add(new Row(trader, shown, (int) trader.offers.stream().filter(offer -> tracker.timesWanted(offer) > 0 && !trader.soldOut(offer)).count()));
		}
		found.sort(Comparator.comparingInt((Row row) -> -row.wanted()).thenComparing(row -> row.trader().displayName()).thenComparingDouble(row -> distance(row.trader())));
		rows = found;
	}

	private double distance(Trader trader) {
		return trader.dimension.equals(minecraft.level.dimension().identifier().toString()) ? Math.sqrt(trader.pos.distToCenterSqr(minecraft.player.position())) : Double.MAX_VALUE;
	}

	private String where(Trader trader) {
		double distance = distance(trader);
		return trader.pos.toShortString() + (distance == Double.MAX_VALUE ? " in " + trader.dimension.substring(trader.dimension.indexOf(':') + 1).replace('_', ' ') : ", " + Text.number(distance) + " blocks");
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (rows.isEmpty()) {
			if (search.isBlank()) message(graphics, "Nobody here yet.", "Open a villager's trades once", "and it shows up here with everything it sells.");
			else message(graphics, "No villager you opened has that.");
			return;
		}
		list(graphics, rows.size(), ROW_HEIGHT, mouseX, mouseY, (g, index, y, hovered) -> row(g, rows.get(index), y, hovered, mouseX, mouseY));
	}

	private void row(GuiGraphicsExtractor graphics, Row row, int y, boolean hovered, int mouseX, int mouseY) {
		Trader trader = row.trader();
		int right = left + panelWidth - 10;
		graphics.item(new ItemStack(WORKSTATIONS.getOrDefault(trader.profession.substring(trader.profession.indexOf(':') + 1), Items.EMERALD)), left + 3, y + 3);
		text(graphics, trader.displayName(), left + 24, y + 3, 130, row.wanted() > 0 ? GREEN : WHITE);
		text(graphics, where(trader), left + 24, y + 13, 130, GREY);

		int x = left + 160;
		for (Offer offer : row.shown()) {
			boolean named = offer.gives().is(Items.ENCHANTED_BOOK);
			int width = TradeRow.width(offer, named) + 6;
			if (x + width > right - 14) break;
			TradeRow.draw(graphics, offer, x, y + 3, named, trader.soldOut(offer), tracker.timesWanted(offer) > 0 ? GREEN : WHITE);
			x += width;
		}
		if (hovered) tooltip(details(trader));
		zone(left, y, panelWidth - 6, ROW_HEIGHT, click -> {
			minecraft.gui.setScreen(null);
			tracker.highlights().show(trader);
		});
		smallButton(graphics, right - 8, y + 5, "x", mouseX, mouseY, click -> {
			tracker.traders().forget(trader);
			findRows();
		});
	}

	private List<Component> details(Trader trader) {
		List<Component> text = new ArrayList<>();
		text.add(Component.literal(trader.displayName()));
		for (Offer offer : trader.offers) {
			boolean soldOut = trader.soldOut(offer);
			text.add(Text.colored(TradeRow.text(offer) + (soldOut ? " (back in about " + Text.clock(trader.restocksIn()) + ")" : ""), soldOut ? ChatFormatting.RED : tracker.timesWanted(offer) > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
		}
		text.add(Text.grey("Seen " + Text.ago(trader.seen)));
		text.add(Text.colored("Click to light it up", ChatFormatting.YELLOW));
		return text;
	}
}
