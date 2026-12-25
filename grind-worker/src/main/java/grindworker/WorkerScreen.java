package grindworker;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Every job with its settings, and the list of what comes next. */
final class WorkerScreen extends Screen {
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GREY = 0xFFA8A8B0;
	private static final int GREEN = 0xFF62E08A;
	private static final int RED = 0xFFFF6B6B;
	private static final int YELLOW = 0xFFFFD35A;
	private static final int PANEL = 0xEC101116;
	private static final int ROW = 0x40FFFFFF;
	private static final int ROW_CHOSEN = 0x703C7BFF;
	private static final int LIST_WIDTH = 104;
	private static final int ROW_HEIGHT = 20;
	private static final int OPTION_HEIGHT = 16;
	private static final Pattern COORDINATES = Pattern.compile("\\s*(-?\\d+)(?:[,\\s]+(-?\\d+))?[,\\s]+(-?\\d+)\\s*");

	private record Option(String name, Supplier<String> value, IntConsumer change, boolean steps) {}

	private record Page(String name, Item icon, String help, List<Option> options, Supplier<Job> job) {}

	private record Zone(int x, int y, int width, int height, Consumer<MouseButtonEvent> action) {
		boolean contains(double mouseX, double mouseY) {
			return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
		}
	}

	private static int chosen;
	private static final List<Job> LIST = new ArrayList<>();

	private final Config config = GrindWorker.config();
	private final Worker worker = GrindWorker.worker();
	private final List<Zone> zones = new ArrayList<>();
	private List<Page> pages = List.of();
	private int left;
	private int top;
	private int panelWidth;
	private int panelHeight;
	private EditBox place;
	private EditBox friend;
	private String problem = "";
	private boolean walksFar;
	private int fish = 0;
	private int waypointScroll;

	WorkerScreen() {
		super(Component.literal("Grind Worker"));
	}

	@Override
	protected void init() {
		panelWidth = Math.min(width - 12, 420);
		panelHeight = Math.min(height - 12, 236);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		pages = pages();
		chosen = Math.min(chosen, pages.size() - 1);
		Page page = pages.get(chosen);
		int right = left + LIST_WIDTH + 8;
		int buttons = panelWidth - LIST_WIDTH - 16;
		if (page.job() != null) {
			addRenderableWidget(Button.builder(Component.literal(LIST.isEmpty() ? "Start" : "Start the list"), pressed -> start()).bounds(right, top + panelHeight - 24, buttons / 2 - 2, 18).build()).active = GrindWorker.isOn();
			addRenderableWidget(Button.builder(Component.literal("Do this later in a list"), pressed -> addToList()).bounds(right + buttons / 2 + 2, top + panelHeight - 24, buttons / 2 - 2, 18).build());
		}
		if (page.name().equals("Go to")) {
			String before = place == null ? "" : place.getValue();
			place = addRenderableWidget(new EditBox(font, right, top + 74, buttons, 16, Component.literal("Place")));
			place.setHint(Component.literal("x y z, or x z"));
			place.setMaxLength(40);
			place.setValue(before);
		}
		if (page.name().equals("Safety")) {
			friend = addRenderableWidget(new EditBox(font, right, top + panelHeight - 24, buttons - 54, 16, Component.literal("Player")));
			friend.setHint(Component.literal("a friend who may come close"));
			friend.setMaxLength(16);
			addRenderableWidget(Button.builder(Component.literal("Add"), pressed -> addFriend()).bounds(right + buttons - 50, top + panelHeight - 25, 50, 18).build());
		}
	}

	private List<Page> pages() {
		return List.of(
				new Page("Build", Items.BRICKS, "Places everything that Litematica shows, from the bottom up, with the right facing. Start it next to the chests with the materials.", List.of(
						number("Blocks per second", () -> config.blocksPerSecond, value -> config.blocksPerSecond = value, 1, 10),
						toggle("Get materials from chests here", () -> config.fetch, on -> config.fetch = on),
						toggle("Climb on dirt or cobblestone", () -> config.towers, on -> config.towers = on),
						toggle("Place blocks that only help", () -> config.helpers, on -> config.helpers = on),
						toggle("Remove wrong blocks", () -> config.clearFirst, on -> config.clearFirst = on)), Build::new),
				new Page("Tunnel", Items.DIAMOND_PICKAXE, "Digs one wide and two high where you look and takes the ores it uncovers. Stops at lava, water, holes and before the pickaxe breaks.", List.of(
						number("Length", () -> config.tunnelLength, value -> config.tunnelLength = value, 1, 10_000),
						toggle("Take ores", () -> config.ores, on -> config.ores = on),
						toggle("Place torches", () -> config.torches, on -> config.torches = on)), () -> new Tunnel(config.tunnelLength)),
				new Page("Lumberjack", Items.DIAMOND_AXE, "Fells whole trees around you and plants new ones. Vanilla cuts every log and climbs big spruces from the inside. Plugin cuts one log and collects what the server drops.", List.of(
						number("Trees", () -> config.trees, value -> config.trees = value, 1, 1000),
						number("Range", () -> config.treeRange, value -> config.treeRange = value, 4, 64),
						new Option("Tree mining", () -> Lumberjack.mode(config), step -> config.treePlugin = !config.treePlugin, false)), () -> new Lumberjack(config.trees)),
				new Page("Farm", Items.WHEAT, "Harvests what is ripe, plants it again and picks everything up. Knows all field crops, nether wart, sugar cane, melons and pumpkins.", List.of(
						number("Range", () -> config.farmRange, value -> config.farmRange = value, 4, 64),
						toggle("Wait and harvest again", () -> config.keepFarming, on -> config.keepFarming = on)), () -> new Farm(config.keepFarming)),
				new Page("Put away", Items.CHEST, "Opens your chests and puts in what each of them already holds. Your hotbar and locked slots stay. " + GrindWorker.keyName(GrindWorker.putAwayKey) + " does it for the chests in reach.", List.of(
						toggle("Also walk to chests further away", () -> walksFar, on -> walksFar = on)), () -> new PutAway(walksFar)),
				new Page("Mend", Items.EXPERIENCE_BOTTLE, "Throws bottles o' enchanting at your feet. Worn items with Mending from your bag go through your off hand one by one.", List.of(), Mend::new),
				new Page("Fish", Items.FISHING_ROD, "Casts where you look and reels in when something bites. Look at the water first.", List.of(
						new Option("Stop after", () -> fish == 0 ? "never" : fish + " bites", step -> fish = Math.clamp(fish + step * 5L, 0, 10_000), true)), () -> new Fish(fish)),
				new Page("Go to", Items.COMPASS, "Walks there without falling, burning or drowning, and opens doors on the way.", List.of(
						new Option("Finds the way", GrindWorker::pathFinder, step -> config.baritone = !config.baritone, false)), this::goTo),
				new Page("Safety", Items.SHIELD, "When a job has to stop. Any movement key stops it too.", List.of(
						toggle("Jobs on this server", GrindWorker::isOn, on -> config.servers.put(GrindWorker.server(), on)),
						toggle("Stop when something hurts you", () -> config.stopWhenHurt, on -> config.stopWhenHurt = on),
						number("Stop below half hearts", () -> config.minHealth, value -> config.minHealth = value, 1, 20),
						toggle("Stop when a player comes close", () -> config.stopNearPlayers, on -> config.stopNearPlayers = on),
						number("Close means blocks", () -> config.playerRange, value -> config.playerRange = value, 4, 256),
						toggle("Eat when hungry", () -> config.eat, on -> config.eat = on),
						number("Uses to leave on a tool", () -> config.spareTool, value -> config.spareTool = value, 1, 500)), null));
	}

	private static Option toggle(String name, BooleanSupplier on, Consumer<Boolean> set) {
		return new Option(name, () -> on.getAsBoolean() ? "on" : "off", step -> set.accept(!on.getAsBoolean()), false);
	}

	private static Option number(String name, IntSupplier value, IntConsumer set, int least, int most) {
		return new Option(name, () -> String.valueOf(value.getAsInt()), step -> set.accept(Math.clamp(value.getAsInt() + (long) step, least, most)), true);
	}

	/** Waypoints of Sanadian HUD in this dimension, by name. */
	@SuppressWarnings("unchecked")
	static Map<String, BlockPos> waypoints() {
		return FabricLoader.getInstance().getObjectShare().get("sanadianhud:places") instanceof Supplier<?> places ? (Map<String, BlockPos>) places.get() : Map.of();
	}

	private Job goTo() {
		String text = place.getValue();
		Matcher matcher = COORDINATES.matcher(text);
		if (matcher.matches()) {
			int x = Integer.parseInt(matcher.group(1));
			int z = Integer.parseInt(matcher.group(3));
			return matcher.group(2) == null ? GoTo.surface(text.strip(), x, z) : new GoTo(text.strip(), new BlockPos(x, Integer.parseInt(matcher.group(2)), z));
		}
		return waypoints().entrySet().stream().filter(entry -> entry.getKey().equalsIgnoreCase(text.strip())).findFirst().map(entry -> (Job) new GoTo(entry.getKey(), entry.getValue())).orElse(null);
	}

	private Job makeJob() {
		try {
			Job job = pages.get(chosen).job().get();
			problem = job == null ? "Type coordinates or pick a waypoint." : "";
			return job;
		} catch (NumberFormatException e) {
			problem = "Those numbers are too big.";
			return null;
		}
	}

	private void start() {
		if (LIST.isEmpty() && !addJob()) return;
		String wrong = worker.start(List.copyOf(LIST));
		LIST.clear();
		if (wrong != null) problem = wrong;
		else minecraft.gui.setScreen(null);
		if (wrong != null) rebuildWidgets();
	}

	private boolean addJob() {
		Job job = makeJob();
		if (job != null) LIST.add(job);
		return job != null;
	}

	private void addToList() {
		if (addJob()) rebuildWidgets();
	}

	private void addFriend() {
		String name = friend.getValue().strip();
		if (name.isEmpty()) return;
		config.friends.add(name);
		config.save();
		friend.setValue("");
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
		if (!GrindWorker.menuKey.matches(event) || getFocused() instanceof EditBox) return false;
		minecraft.gui.setScreen(null);
		return true;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		setFocused(null);
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		for (int i = zones.size() - 1; i >= 0; i--) {
			if (!zones.get(i).contains(event.x(), event.y())) continue;
			zones.get(i).action().accept(event);
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
		waypointScroll = Math.max(0, waypointScroll - (int) Math.signum(vertical));
		return true;
	}

	// Drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		zones.clear();
		graphics.fill(left, top, left + panelWidth, top + panelHeight, PANEL);
		graphics.fill(left, top, left + panelWidth, top + 1, 0xFF3C7BFF);
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		for (int i = 0; i < pages.size(); i++) drawTab(graphics, i, mouseX, mouseY);
		Page page = pages.get(chosen);
		int x = left + LIST_WIDTH + 8;
		int right = left + panelWidth - 8;
		graphics.text(font, page.name(), x, top + 9, WHITE);
		int y = top + 22;
		for (FormattedCharSequence line : font.split(Component.literal(page.help()), right - x)) {
			graphics.text(font, line, x, y, GREY);
			y += 10;
		}
		y = Math.max(y + 5, top + 58);
		for (Option option : page.options()) {
			drawOption(graphics, option, x, y, right, mouseX, mouseY);
			y += OPTION_HEIGHT;
		}
		if (page.name().equals("Go to")) drawWaypoints(graphics, x, top + 96, right, mouseX, mouseY);
		if (page.name().equals("Safety")) drawFriends(graphics, x, y + 3, right, mouseX, mouseY);
		else drawList(graphics, x, right, mouseX, mouseY);
	}

	private void drawTab(GuiGraphicsExtractor graphics, int index, int mouseX, int mouseY) {
		int x = left + 5;
		int y = top + 6 + index * (ROW_HEIGHT + 4);
		int height = ROW_HEIGHT + 2;
		boolean hovered = mouseX >= x && mouseX < x + LIST_WIDTH - 6 && mouseY >= y && mouseY < y + height;
		if (index == chosen || hovered) graphics.fill(x, y, x + LIST_WIDTH - 6, y + height, index == chosen ? ROW_CHOSEN : ROW);
		graphics.item(new ItemStack(pages.get(index).icon()), x + 3, y + 3);
		graphics.text(font, pages.get(index).name(), x + 24, y + 7, index == chosen ? WHITE : GREY);
		zones.add(new Zone(x, y, LIST_WIDTH - 6, height, click -> {
			chosen = index;
			problem = "";
			rebuildWidgets();
		}));
	}

	private void drawOption(GuiGraphicsExtractor graphics, Option option, int x, int y, int right, int mouseX, int mouseY) {
		String value = option.value().get();
		boolean hovered = mouseX >= x && mouseX < right && mouseY >= y && mouseY < y + OPTION_HEIGHT - 2;
		graphics.fill(x, y, right, y + OPTION_HEIGHT - 2, hovered ? 0x40FFFFFF : 0x20FFFFFF);
		graphics.text(font, option.name(), x + 4, y + 3, WHITE);
		if (!option.steps()) {
			graphics.text(font, value, right - 4 - font.width(value), y + 3, value.equals("on") ? GREEN : RED);
			zones.add(new Zone(x, y, right - x, OPTION_HEIGHT - 2, click -> change(option, 1)));
			return;
		}
		int middle = right - 38;
		graphics.centeredText(font, value, middle, y + 3, YELLOW);
		smallButton(graphics, right - 74, y + 1, "-", mouseX, mouseY, click -> change(option, click.hasShiftDown() ? -10 : -1));
		smallButton(graphics, right - 14, y + 1, "+", mouseX, mouseY, click -> change(option, click.hasShiftDown() ? 10 : 1));
	}

	private void change(Option option, int step) {
		option.change().accept(step);
		config.save();
		if (option.name().equals("Jobs on this server")) rebuildWidgets();
	}

	private void smallButton(GuiGraphicsExtractor graphics, int x, int y, String text, int mouseX, int mouseY, Consumer<MouseButtonEvent> action) {
		boolean hovered = mouseX >= x && mouseX < x + 12 && mouseY >= y && mouseY < y + 12;
		graphics.fill(x, y, x + 12, y + 12, hovered ? 0xFF5A6BA8 : 0xFF343846);
		graphics.centeredText(font, text, x + 6, y + 2, WHITE);
		zones.add(new Zone(x, y, 12, 12, action));
	}

	private void drawWaypoints(GuiGraphicsExtractor graphics, int x, int y, int right, int mouseX, int mouseY) {
		List<Map.Entry<String, BlockPos>> places = List.copyOf(waypoints().entrySet());
		if (places.isEmpty()) {
			graphics.text(font, "Waypoints from Sanadian HUD show up here.", x, y, GREY);
			return;
		}
		int fit = (top + panelHeight - 52 - y) / 13;
		waypointScroll = Math.clamp(waypointScroll, 0, Math.max(0, places.size() - fit));
		for (int i = 0; i < Math.min(fit, places.size() - waypointScroll); i++) {
			Map.Entry<String, BlockPos> entry = places.get(i + waypointScroll);
			int rowY = y + i * 13;
			boolean hovered = mouseX >= x && mouseX < right && mouseY >= rowY && mouseY < rowY + 12;
			graphics.fill(x, rowY, right, rowY + 12, hovered ? 0x40FFFFFF : 0x20FFFFFF);
			graphics.text(font, entry.getKey(), x + 4, rowY + 2, WHITE);
			String where = entry.getValue().getX() + " " + entry.getValue().getY() + " " + entry.getValue().getZ();
			graphics.text(font, where, right - 4 - font.width(where), rowY + 2, GREY);
			zones.add(new Zone(x, rowY, right - x, 12, click -> place.setValue(entry.getKey())));
		}
	}

	private void drawFriends(GuiGraphicsExtractor graphics, int x, int y, int right, int mouseX, int mouseY) {
		if (config.friends.isEmpty()) return;
		graphics.text(font, "May come close (click to remove):", x, y, GREY);
		int at = x;
		y += 11;
		for (String name : List.copyOf(config.friends)) {
			int nameWidth = font.width(name) + 6;
			if (at + nameWidth > right) {
				at = x;
				y += 11;
				if (y > top + panelHeight - 36) return;
			}
			graphics.text(font, name, at, y, GREEN);
			zones.add(new Zone(at, y, nameWidth, 10, click -> {
				config.friends.remove(name);
				config.save();
			}));
			at += nameWidth;
		}
	}

	private void drawList(GuiGraphicsExtractor graphics, int x, int right, int mouseX, int mouseY) {
		int y = top + panelHeight - 37;
		String text;
		int color = GREY;
		if (!GrindWorker.isOn()) {
			text = "Off on this server. Switch it on under Safety.";
			color = YELLOW;
		} else if (!problem.isEmpty()) {
			text = problem;
			color = RED;
		} else if (!LIST.isEmpty()) {
			text = "List: " + LIST.stream().map(Job::name).collect(Collectors.joining(", ")) + "  (click to clear)";
			color = GREEN;
			zones.add(new Zone(x, y - 1, right - x, 11, click -> {
				LIST.clear();
				rebuildWidgets();
			}));
		} else {
			text = worker.lastResult();
		}
		graphics.text(font, font.width(text) <= right - x ? text : font.plainSubstrByWidth(text, right - x - font.width("...")) + "...", x, y, color);
	}
}
