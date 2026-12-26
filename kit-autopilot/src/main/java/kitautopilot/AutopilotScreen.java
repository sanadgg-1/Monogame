package kitautopilot;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import kittracker.Locks;
import kittracker.gui.TrackerScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** The Autopilot tab: a switch for every part, and its limits. */
final class AutopilotScreen extends TrackerScreen {
	private static final int ROW_HEIGHT = 34;
	private static final int BUTTON = 12;
	/** From the minus to the end of the plus. */
	private static final int STEPS_WIDTH = 72;

	/**
	 * @param value what is shown on the right
	 * @param change called with how far to move, or 1 for a plain click
	 * @param steps whether it has minus and plus buttons
	 * @param click for a click on the value between those buttons, or null
	 */
	private record Row(String name, String help, BooleanSupplier on, Supplier<String> value, IntConsumer change, boolean steps, Runnable click) {}

	private final Config config = KitAutopilot.config();
	private List<Row> rows = List.of();

	AutopilotScreen() {
		super("Kit Autopilot");
	}

	@Override
	protected void init() {
		super.init();
		listTop = 34;
		String roll = KitAutopilot.keyName(KitAutopilot.rollKey);
		String pack = KitAutopilot.keyName(KitAutopilot.packKey);
		rows = List.of(
				toggle("On this server", "Switches everything below off for this server only", KitAutopilot::isOn, on -> config.servers.put(KitAutopilot.server(), on)),
				toggle("Kit Buyer", "Click a villager to buy and sell what your plan asks for. Sneak to trade yourself", () -> config.buyer, on -> config.buyer = on),
				toggle("Buy while walking past", "Opens every villager in reach that has a trade for your plan", () -> config.walkPast, on -> config.walkPast = on),
				limit("Highest price", "Leaves trades alone that cost more emeralds per item. Click the number for no limit", () -> config.buyLimit, value -> config.buyLimit = value, 40),
				toggle("Auto Anvil", "Open an anvil, grindstone or smithing table to finish gear you carry. Sneak with an empty hand to use it yourself", () -> config.workshop, on -> config.workshop = on),
				new Row("Item lock", Locks.isHud() ? "Sanadian HUD does this: hold Alt and click an item" : "Hold Alt and click an item in your inventory or hotbar. It stays there, and every mod leaves it alone", () -> tracker.settings().locks, () -> Locks.isHud() ? "HUD" : tracker.settings().locks ? "on" : "off", step -> {
					if (Locks.isHud()) return;
					tracker.settings().locks = !tracker.settings().locks;
					tracker.changed();
				}, false, null),
				toggle("Kit Packer", "Buttons beside chests and shulker boxes. " + pack + " packs one kit", () -> config.packer, on -> config.packer = on),
				toggle("Auto Brewer", "Open a brewing stand to brew what your plan asks for. Sneak with an empty hand to use it yourself", () -> config.brewer, on -> config.brewer = on),
				toggle("Auto Smelter", "Open a furnace, blast furnace or smoker to smelt what your plan asks for in all of them", () -> config.smelter, on -> config.smelter = on),
				toggle("Auto Crafter", "Open a crafting table to craft what your kits need. Sneak with an empty hand to craft yourself", () -> config.crafter, on -> config.crafter = on),
				toggle("Auto Enchanter", "Open an enchanting table to enchant all clean diamond gear you carry at level 30", () -> config.enchanter, on -> config.enchanter = on),
				toggle("Enchant books too", "Auto Enchanter also uses the plain books you carry", () -> config.enchantBooks, on -> config.enchantBooks = on),
				toggle("Librarian Roller", "Look at a new librarian's lectern and press " + roll + " to start or stop. Carry a few spare lecterns", () -> config.roller, on -> config.roller = on),
				new Row("Roll for", "Click to pick a book. Your plan means any book you need that no known villager sells", () -> true,
						() -> config.rollFor.isEmpty() ? "your plan" : KitAutopilot.name(config.rollFor), step -> minecraft.gui.setScreen(new PickBookScreen()), false, null),
				limit("Highest price to roll", "Keeps rolling when the book costs more emeralds. Click the number for no limit", () -> config.maxRollPrice, value -> config.maxRollPrice = value, 30),
				number("Clicks per second", "Higher is faster, but some servers kick for too many", () -> config.packetsPerSecond, value -> config.packetsPerSecond = Math.max(5, value), 200));
	}

	private Row toggle(String name, String help, BooleanSupplier on, Consumer<Boolean> set) {
		return new Row(name, help, on, () -> on.getAsBoolean() ? "on" : "off", step -> set.accept(!on.getAsBoolean()), false, null);
	}

	private Row number(String name, String help, Supplier<Integer> value, IntConsumer set, int max) {
		return new Row(name, help, () -> true, () -> String.valueOf(value.get()), step -> set.accept(Math.clamp(value.get() + step, 1, max)), true, null);
	}

	/** An amount of emeralds, with no limit as the step after the highest one. */
	private Row limit(String name, String help, Supplier<Integer> value, IntConsumer set, int usual) {
		IntConsumer change = step -> {
			int next = (value.get() == Config.NO_LIMIT ? Config.MOST + 1 : value.get()) + step;
			set.accept(next > Config.MOST ? Config.NO_LIMIT : Math.max(1, next));
		};
		return new Row(name, help, () -> true, () -> value.get() == Config.NO_LIMIT ? "no limit" : String.valueOf(value.get()), change, true, () -> set.accept(value.get() == Config.NO_LIMIT ? usual : Config.NO_LIMIT));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		list(graphics, rows.size(), ROW_HEIGHT, mouseX, mouseY, (g, index, y, hovered) -> {
			Row row = rows.get(index);
			int right = left + panelWidth - 12;
			String value = row.value().get();
			g.text(font, row.name(), left + 6, y + 4, WHITE);
			int textRight = right - Math.max(row.steps() ? STEPS_WIDTH : 56, font.width(value)) - 8;
			List<FormattedCharSequence> help = font.split(Component.literal(row.help()), textRight - left - 6);
			for (int line = 0; line < Math.min(2, help.size()); line++) g.text(font, help.get(line), left + 6, y + 14 + line * 9, GREY);
			if (row.steps()) {
				int start = right - STEPS_WIDTH;
				smallButton(g, start, y + 10, "-", mouseX, mouseY, click -> change(row, click.hasShiftDown() ? -10 : -1));
				g.centeredText(font, value, right - STEPS_WIDTH / 2, y + 12, row.click() == null ? WHITE : YELLOW);
				if (row.click() != null) {
					zone(start + BUTTON, y + 10, STEPS_WIDTH - 2 * BUTTON, BUTTON, click -> {
						row.click().run();
						config.save();
					});
				}
				smallButton(g, right - BUTTON, y + 10, "+", mouseX, mouseY, click -> change(row, click.hasShiftDown() ? 10 : 1));
			} else {
				rightText(g, value, right, y + 12, value.equals("on") ? GREEN : value.equals("off") ? RED : YELLOW);
				zone(left, y, panelWidth - 8, ROW_HEIGHT, click -> {
					if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) change(row, 1);
				});
			}
		});
	}

	private void change(Row row, int step) {
		row.change().accept(step);
		config.save();
	}
}
