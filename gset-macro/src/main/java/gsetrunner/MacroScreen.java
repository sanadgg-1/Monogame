package gsetrunner;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import grindworker.Chests;
import grindworker.Field;
import grindworker.GrindWorker;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import kittracker.KitTracker;
import kittracker.Things;
import kittracker.Trader;
import kittracker.Tracker;
import kittracker.plan.Gear;
import kittracker.plan.KitPlan;
import kittracker.plan.Thing;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** The menu: pages on the left, and what belongs to the chosen one on the right. */
final class MacroScreen extends Screen {
	enum Page {
		MACRO("Macro"), EMERALDS("Emeralds"), PLACES("Places"), VILLAGERS("Villagers"), SETTINGS("Settings"), LOG("Log");

		final String title;

		Page(String title) {
			this.title = title;
		}
	}

	private static final int MOST_WIDTH = 470;
	private static final int MOST_HEIGHT = 290;
	private static final int EDGE = 10;
	private static final int SIDE = 92;
	private static final int HEADER = 24;
	private static final int ENTRY = 20;
	private static final int ROW = 24;
	private static final int HELP_LINE = 9;
	private static final int GAP = 3;
	private static final int HELP_LINES = 3;
	private static final int LOG_LINES = 60;
	private static final int SCROLL_STEP = 20;
	private static final int REFRESH_TICKS = 10;
	private static final int FIELD_SEARCH = 48;

	private static final int WINDOW = 0xF0151719;
	private static final int SIDEBAR = 0xF0101214;
	private static final int CARD = 0xFF202326;
	private static final int CARD_HOT = 0xFF2A2E32;
	private static final int BAD = 0xFFFF6E6E;
	private static final int OFF = 0xFF55595E;

	/** Stays where it was the last time. */
	private static Page page = Page.MACRO;

	/** @param on for a switch, or null for a text on the right @param click null for something that only tells */
	private record Row(String name, String help, String value, int color, Boolean on, Consumer<MouseButtonEvent> click) {}

	private record Zone(int x, int y, int width, int height, Consumer<MouseButtonEvent> action) {
		boolean contains(double mouseX, double mouseY) {
			return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
		}
	}

	private final Tracker tracker = KitTracker.tracker();
	private final Config config = GsetRunner.config();
	private final Map<Spot, Config.Place> places = GsetRunner.places();
	private final List<Zone> zones = new ArrayList<>();
	private int left;
	private int top;
	private int windowWidth;
	private int windowHeight;
	private double scroll;
	private int contentHeight;
	private int ticks;
	/** What a click could not do. */
	private String problem = "";
	/** Whether the log is in the clipboard now. */
	private boolean copied;
	/** A rectangle of podzol in sight, or null. */
	private Field field;
	private List<BlockPos> barrels = List.of();

	MacroScreen() {
		super(Component.literal(Run.NAME));
	}

	@Override
	protected void init() {
		windowWidth = Math.min(width - 2 * EDGE, MOST_WIDTH);
		windowHeight = Math.min(height - 2 * EDGE, MOST_HEIGHT);
		left = (width - windowWidth) / 2;
		top = (height - windowHeight) / 2;
		tracker.refresh();
		look();
	}

	/** Looks what there is in the world for the Places page. */
	private void look() {
		Config.Place trees = places.get(Spot.TREES);
		field = trees == null ? Field.near(minecraft.level, minecraft.player.blockPosition(), FIELD_SEARCH)
				: minecraft.level.isLoaded(trees.pos()) ? Field.near(minecraft.level, trees.pos(), GrindWorker.config().treeRange) : null;
		List<BlockPos> others = new ArrayList<>();
		for (Spot spot : List.of(Spot.WOOD, Spot.EMERALDS, Spot.STASH)) if (places.containsKey(spot)) others.add(places.get(spot).pos());
		barrels = places.containsKey(Spot.WORKSHOP) ? new Depot(places.get(Spot.WORKSHOP).pos(), others).chests() : List.of();
	}

	@Override
	public void tick() {
		if (++ticks % REFRESH_TICKS == 0 && tracker.storage() != null) tracker.refresh();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean isInGameUi() {
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (super.keyPressed(event)) return true;
		if (!GsetRunner.menuKey.matches(event)) return false;
		onClose();
		return true;
	}

	// Rows

	private List<Row> rows() {
		List<Row> rows = page();
		if (problem.isEmpty() || fitsOnTop()) return rows;
		List<Row> all = new ArrayList<>(rows);
		all.addFirst(info("Needs you", problem, "", BAD));
		return all;
	}

	/** Whether the problem has room next to the title. */
	private boolean fitsOnTop() {
		return font.width(problem) <= topWidth();
	}

	private int topWidth() {
		return windowWidth - SIDE - 24 - font.width(page.title);
	}

	private List<Row> page() {
		return switch (page) {
			case MACRO -> macro();
			case EMERALDS -> emeralds();
			case PLACES -> places();
			case VILLAGERS -> villagers();
			case SETTINGS -> settings();
			case LOG -> log();
		};
	}

	private static Row info(String name, String help, String value, int color) {
		return new Row(name, help, value, color, null, null);
	}

	private Row toggle(String name, String help, boolean on, Runnable change) {
		return new Row(name, help, "", Panel.TEXT, on, click -> {
			change.run();
			config.save();
			GrindWorker.config().save();
		});
	}

	private List<Row> macro() {
		List<Row> rows = new ArrayList<>();
		Run run = GsetRunner.run();
		HandIndex index = GsetRunner.handIndex();
		String missing = GsetRunner.whyNoBaritone();
		if (missing != null) rows.add(info("Path finder", missing, "", BAD));
		for (Config.Macro macro : Config.Macro.values()) {
			String help = switch (macro) {
				case EMERALDS -> "Buys glass, makes panes and trades them back, until you stop it. Needs an emerald stash and cured villagers";
				case GSETS -> "Buys everything for the kits with your emerald stash. XP comes from trading more panes";
				case BOTH -> "Gets the emeralds first, " + (config.panes ? "with glass panes" : "with wood") + ", then makes the kits";
			};
			rows.add(mode(macro.title, help, config.macro == macro, () -> config.macro = macro));
		}
		if (run != null && run.macro() == Config.Macro.EMERALDS) {
			rows.add(info(run.stage(), Panel.capital(run.doing()), "round " + run.panes().rounds(), Panel.TEXT));
			rows.add(info("Emeralds per hour", "+" + run.panes().shown() + " so far", Panel.emeraldsPerHour(run), Panel.ACCENT));
		} else if (run != null) {
			rows.add(info(run.stage(), Panel.capital(run.doing()), Panel.timeLeft(run.pace()), Panel.TEXT));
			rows.add(info("Gsets per hour", "From how fast it went so far, with walking and waiting", Panel.perHour(run.pace()), Panel.ACCENT));
		} else if (index != null) {
			rows.add(info("Index", "Click every villager that glows once. Then it starts by itself", index.known() + " / " + index.all(), Panel.WARN));
		} else if (GrindWorker.worker().lastResult().startsWith(Run.NAME)) {
			rows.add(info("Last time", GrindWorker.worker().lastResult().substring(Run.NAME.length()).replaceFirst("^:? ?", ""), "", Panel.TEXT));
		}
		for (String line : GsetRunner.needsYou()) rows.add(info("Needs you", line, "", Panel.WARN));
		if (config.macro == Config.Macro.EMERALDS) return rows;
		KitPlan plan = tracker.plan();
		rows.add(new Row("How many gsets", "Of the kit " + tracker.kit().name + ". Click for one more, right-click for one less", plan.complete() + " / " + tracker.kit().wanted, Panel.TEXT, null, click -> {
			tracker.kit().wanted = Math.max(1, tracker.kit().wanted + (isRightClick(click) ? -1 : 1));
			tracker.changed();
		}));
		rows.add(new Row("Kit", tracker.kit().lines.isEmpty() ? "Empty. Click to put a god set or anything else together" : "Click to change what is in it, or to see the whole plan", "open", Panel.ACCENT, null, click -> minecraft.gui.setScreen(KitTracker.screen())));
		plan.lines().forEach((thing, line) -> rows.add(info(name(thing), "", line.have() + " / " + line.need(), line.have() >= line.need() ? Panel.ACCENT : Panel.DIM)));
		return rows;
	}

	private String name(Thing thing) {
		return switch (thing) {
			case Thing.Plain(String key) -> Things.name(key, tracker.registries());
			case Gear gear -> Things.name(gear.item(), tracker.registries());
		};
	}

	private List<Row> emeralds() {
		boolean plugin = GrindWorker.config().treePlugin;
		boolean trees = !config.usesPanes();
		List<Row> rows = new ArrayList<>();
		rows.add(mode("Glass panes", "Glass from a librarian, panes at the crafting table next to your cartographer, and more emeralds back", !trees, () -> config.panes = true));
		rows.add(mode("Trees, vanilla", "Cuts every log of a tree", trees && !plugin, () -> trees(false)));
		rows.add(mode("Trees, insta mine", "For servers where the whole tree comes down: cuts one log, fills the rectangle with saplings and collects the logs", trees && plugin, () -> trees(true)));
		Run run = GsetRunner.run();
		if (!trees) paneRows(rows, run);
		if (config.macro == Config.Macro.EMERALDS) return rows;
		Sums sums = run != null && run.sums() != null ? run.sums() : Sums.of(tracker.plan(), tracker, Sums.logsMissing(tracker.plan(), tracker), 0);
		String prices = run != null || tracker.usesRealTrades() ? "With the prices of your villagers" : "With usual prices, until your villagers are known";
		rows.add(info("The kits take", prices, sums.needed() + " emeralds", Panel.TEXT));
		rows.add(info("You have", "In your bag and your chests", sums.have() + " emeralds", sums.have() >= sums.needed() ? Panel.ACCENT : Panel.TEXT));
		if (!trees) return rows;
		rows.add(info("Your wood brings", sums.price() == 0 ? "Nothing has to be sold" : "At " + Math.round(sums.price()) + " sticks for an emerald", sums.wood() + " emeralds", Panel.TEXT));
		rows.add(info("Still to chop", sums.logs() == 0 ? "What is there is enough" : "Only what is missing", sums.logs() + " logs", sums.logs() == 0 ? Panel.ACCENT : Panel.WARN));
		return rows;
	}

	/** Only {@link Config.Macro#BOTH} can do with wood. */
	private void trees(boolean plugin) {
		GrindWorker.config().treePlugin = plugin;
		config.panes = false;
		config.macro = Config.Macro.BOTH;
	}

	/** What the glass panes bring with the prices here. */
	private void paneRows(List<Row> rows, Run run) {
		Config.Place hall = places.get(Spot.VILLAGERS);
		Sellers sellers = run != null && run.sellers() != null ? run.sellers() : new Sellers(tracker, hall == null ? minecraft.player.blockPosition() : hall.pos(), config.hallRange, Sellers::isForPanes, id -> false);
		var glass = sellers.trading(Items.EMERALD, Items.GLASS);
		var panes = sellers.trading(Items.GLASS_PANE, Items.EMERALD);
		rows.add(info("Glass", glass.isEmpty() ? "Nobody whose trades are known sells it. A librarian does from journeyman on" : "From " + glass.size() + (glass.size() == 1 ? " librarian" : " librarians"),
				glass.isEmpty() ? "none" : Math.round(1 / glass.getFirst().price()) + " for an emerald", glass.isEmpty() ? BAD : Panel.TEXT));
		rows.add(info("Glass panes", panes.isEmpty() ? "Nobody whose trades are known buys them. A cartographer does from apprentice on" : "To " + panes.size() + (panes.size() == 1 ? " cartographer" : " cartographers"),
				panes.isEmpty() ? "none" : Math.round(panes.getFirst().price()) + " for an emerald", panes.isEmpty() ? BAD : Panel.TEXT));
		double factor = Panes.factor(sellers);
		if (factor > 0) rows.add(info("One emerald becomes", factor > 1 ? "With the best prices here" : "That is a loss. Cure your cartographers first, then click Index again on the Villagers page", String.format(Locale.ROOT, "%.1f", factor), factor > 1 ? Panel.ACCENT : BAD));
	}

	/** Everything to find out what went wrong. */
	private List<Row> log() {
		List<Row> rows = new ArrayList<>();
		Path latest = Journal.latest();
		rows.add(new Row("Copy the log", latest == null ? "There is none yet. It begins with the next start" : "Copies all of it, to paste it wherever you want to send it", copied ? "copied" : latest == null ? "" : "copy", Panel.ACCENT, null, click -> {
			String text = Journal.text();
			if (text == null) problem = "There is no log yet";
			else minecraft.keyboardHandler.setClipboard(text);
			copied = text != null;
		}));
		rows.add(new Row("Open the folder", "One file for each of the last 10 runs" + (latest == null ? "" : ". The newest is " + latest.getFileName()), "open", Panel.ACCENT, null, click -> {
			try {
				Files.createDirectories(Journal.folder());
				Blaze3D.openPath(Journal.folder());
			} catch (IOException e) {
				problem = "The folder can't be opened";
			}
		}));
		rows.add(toggle("Write a log", "Every step, trade, count and error of a run. Without your name, the server and where your base is", config.log, () -> config.log = !config.log));
		List<String> last = Journal.last();
		if (!last.isEmpty()) rows.add(info("The last lines", String.join("\n", last), "", Panel.TEXT));
		return rows;
	}

	private Row mode(String name, String help, boolean chosen, Runnable choose) {
		return new Row(name, help, chosen ? "chosen" : "", Panel.ACCENT, null, click -> {
			choose.run();
			config.save();
			GrindWorker.config().save();
		});
	}

	private List<Row> places() {
		List<Row> rows = new ArrayList<>();
		for (Spot spot : Spot.values()) {
			Config.Place place = places.get(spot);
			if (spot == Spot.TREES && place == null && field != null && isUsed(spot)) {
				BlockPos beside = field.corner().offset(-1, 0, -1);
				rows.add(new Row(spot.title, "There is a rectangle of " + field.describe() + " podzol in sight. Click if these trees are yours", "use " + field.corner().toShortString(), Panel.WARN, null, click -> put(spot, beside)));
				continue;
			}
			if (place == null && !isUsed(spot)) continue;
			String help = place == null ? spot.help : (spot.isChest() ? "Click to change it to the chest you look at" : "Click to change it to where you stand") + ". Right-click to forget";
			if (spot == Spot.TREES && field != null) help = field.describe() + " podzol, which takes " + field.size() + " saplings. Right-click to forget";
			if (spot == Spot.WORKSHOP && place != null) help = barrels.isEmpty() ? "Place a few barrels here. Books and gear wait there while it chops" : barrels.size() + (barrels.size() == 1 ? " barrel" : " barrels") + " for books and gear. Right-click to forget";
			rows.add(new Row(spot.title, help, place == null ? "set here" : place.pos().toShortString(), place == null ? spot == Spot.VILLAGERS || spot == Spot.EMERALDS ? BAD : Panel.WARN : spot == Spot.WORKSHOP && barrels.isEmpty() ? Panel.WARN : Panel.ACCENT, null, click -> {
				if (isRightClick(click)) places.remove(spot);
				else set(spot);
				config.save();
				look();
			}));
		}
		return rows;
	}

	/** Whether the chosen macro goes there. */
	private boolean isUsed(Spot spot) {
		return switch (spot) {
			case EMERALDS -> config.usesPanes();
			case TREES, WOOD -> !config.usesPanes();
			case VILLAGERS -> true;
			default -> config.macro != Config.Macro.EMERALDS;
		};
	}

	private void put(Spot spot, BlockPos pos) {
		places.put(spot, new Config.Place(pos.getX(), pos.getY(), pos.getZ(), Mth.wrapDegrees(minecraft.player.getYRot()), minecraft.player.getXRot()));
		config.save();
		look();
	}

	private void set(Spot spot) {
		var player = minecraft.player;
		BlockPos pos = BlockPos.containing(player.getX(), player.getY() + 0.2, player.getZ());
		if (spot.isChest()) {
			HitResult hit = player.pick(player.blockInteractionRange(), 1, false);
			if (!(hit instanceof BlockHitResult block) || !Chests.isChest(minecraft.level.getBlockState(block.getBlockPos()))) {
				problem = "Look at the chest first, then open this again";
				return;
			}
			pos = Chests.main(minecraft.level, block.getBlockPos());
		}
		problem = "";
		put(spot, pos);
	}

	private List<Row> villagers() {
		List<Row> rows = new ArrayList<>();
		Config.Place hall = places.get(Spot.VILLAGERS);
		BlockPos middle = hall == null ? minecraft.player.blockPosition() : hall.pos();
		List<Villager> here = Sellers.nearby(middle, config.hallRange);
		int known = (int) here.stream().filter(villager -> Sellers.isKnown(tracker, villager)).count();
		rows.add(info("In sight", here.isEmpty() ? "Go to your hall to count them" : "Villagers with a job whose trades are known, of all that are in sight", known + " / " + here.size(), known == here.size() && known > 0 ? Panel.ACCENT : Panel.WARN));
		rows.add(new Row("Who opens them", config.indexByHand ? "You click every villager that glows once, then the macro starts. Click to let the macro do it" : "The macro goes to every villager that it does not know yet. Click to do it yourself",
				config.indexByHand ? "you" : "macro", Panel.ACCENT, null, click -> {
			config.indexByHand = !config.indexByHand;
			config.save();
		}));
		rows.add(new Row("Size of the hall", "Up to this many blocks from the middle. Click for more, right-click for less", config.hallRange + " blocks", Panel.TEXT, null, click -> {
			config.hallRange = Math.clamp(config.hallRange + (isRightClick(click) ? -8 : 8), 8, 64);
			config.save();
		}));
		rows.add(new Row("Index again", "Forgets the trades of everyone here, for example after you cured them", "forget", BAD, null, click -> here.stream().map(villager -> tracker.traders().get(villager.getUUID())).filter(trader -> trader != null).toList().forEach(tracker.traders()::forget)));
		for (Villager villager : here) {
			Trader trader = tracker.traders().get(villager.getUUID());
			if (trader == null) {
				rows.add(info(villager.getVillagerData().profession().value().name().getString() + " at " + villager.blockPosition().toShortString(), "Not opened yet", "?", Panel.WARN));
				continue;
			}
			String trades = String.join(", ", trader.offers.stream().map(offer -> offer.cost().getCount() + " " + offer.cost().getHoverName().getString() + " for " + (offer.gives().getCount() > 1 ? offer.gives().getCount() + " " : "") + Things.name(kittracker.Offer.key(offer.gives()), tracker.registries())).toList());
			rows.add(info(trader.displayName(), trades, villager.blockPosition().toShortString(), Panel.DIM));
		}
		return rows;
	}

	private List<Row> settings() {
		grindworker.Config worker = GrindWorker.config();
		List<Row> rows = new ArrayList<>();
		rows.add(toggle("Box at the top right", "Shows the stage, what it is doing and gsets per hour while the macro is active", config.panel, () -> config.panel = !config.panel));
		if (config.usesPanes()) {
			rows.add(toggle("Drop the panes", "Throws them on the ground and sells them from there, so that one round is as big as it can be. Switch it off if your server clears dropped items", config.dropPanes, () -> config.dropPanes = !config.dropPanes));
			rows.add(toggle("Store emerald blocks", "Packs what the Emeralds macro makes into blocks, so that a chest holds nine times as much. It unpacks what it needs", config.packEmeralds, () -> config.packEmeralds = !config.packEmeralds));
		}
		rows.add(toggle("Wait for restocks", "Waits for sold out villagers and for trees when nothing else is left to do", config.waits, () -> config.waits = !config.waits));
		rows.add(toggle("XP before waiting", "Finishes the gear it has all books for before it waits. Off leaves the XP farm and the anvil for the very end", config.xpBeforeWaiting, () -> config.xpBeforeWaiting = !config.xpBeforeWaiting));
		rows.add(toggle("Walk with Baritone", "Off uses the built-in path finder, which gets stuck more easily", worker.baritone, () -> worker.baritone = !worker.baritone));
		rows.add(toggle("Stop when hurt", "Stops as soon as something hurts you, except at the XP farm", worker.stopWhenHurt, () -> worker.stopWhenHurt = !worker.stopWhenHurt));
		rows.add(toggle("Stop near players", "Stops when somebody who was not there before comes within " + worker.playerRange + " blocks", worker.stopNearPlayers, () -> worker.stopNearPlayers = !worker.stopNearPlayers));
		rows.add(toggle("Eat", "Eats what is in the bag when it is hungry", worker.eat, () -> worker.eat = !worker.eat));
		rows.add(new Row("Lowest health", "Stops below this. Click for more, right-click for less", worker.minHealth / 2.0 + " hearts", Panel.TEXT, null, click -> {
			worker.minHealth = Math.clamp(worker.minHealth + (isRightClick(click) ? -1 : 1), 1, 19);
			worker.save();
		}));
		return rows;
	}

	// Drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		if (tracker.plan() == null || tracker.storage() == null) return;
		zones.clear();
		graphics.fill(left, top, left + windowWidth, top + windowHeight, WINDOW);
		graphics.fill(left, top, left + SIDE, top + windowHeight, SIDEBAR);
		graphics.outline(left, top, windowWidth, windowHeight, Panel.EDGE);
		graphics.fill(left, top, left + windowWidth, top + 1, Panel.ACCENT);
		graphics.text(font, "GSET MACRO", left + 10, top + 9, Panel.ACCENT);
		int y = top + HEADER + 4;
		for (Page entry : Page.values()) {
			boolean chosen = page == entry;
			boolean hot = isOver(mouseX, mouseY, left, y, SIDE, ENTRY);
			if (chosen || hot) graphics.fill(left + 1, y, left + SIDE, y + ENTRY, chosen ? CARD_HOT : CARD);
			if (chosen) graphics.fill(left + 1, y, left + 3, y + ENTRY, Panel.ACCENT);
			graphics.text(font, entry.title, left + 10, y + 6, chosen ? Panel.TEXT : Panel.DIM);
			zones.add(new Zone(left, y, SIDE, ENTRY, click -> show(entry)));
			y += ENTRY;
		}
		startButton(graphics, mouseX, mouseY);
		boolean isFine = problem.isEmpty() || !fitsOnTop();
		String title = isFine ? GsetRunner.isActive() ? "Running. Press " + GsetRunner.name(GsetRunner.runKey) + " or move to stop" : "Press " + GsetRunner.name(GsetRunner.runKey) + " to start" : problem;
		graphics.text(font, page.title, left + SIDE + 8, top + 9, Panel.TEXT);
		String shown = shorten(title, topWidth());
		graphics.text(font, shown, left + windowWidth - 8 - font.width(shown), top + 9, isFine ? Panel.DIM : BAD);
		list(graphics, mouseX, mouseY);
	}

	private void startButton(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		boolean active = GsetRunner.isActive();
		int x = left + 8;
		int y = top + windowHeight - 26;
		int buttonWidth = SIDE - 16;
		boolean hot = isOver(mouseX, mouseY, x, y, buttonWidth, 18);
		graphics.fill(x, y, x + buttonWidth, y + 18, active ? hot ? 0xFFE05555 : 0xFFB84444 : hot ? 0xFF35C98C : 0xFF239B6C);
		graphics.centeredText(font, active ? "Stop" : "Start", x + buttonWidth / 2, y + 5, Panel.TEXT);
		zones.add(new Zone(x, y, buttonWidth, 18, click -> startOrStop()));
	}

	private void startOrStop() {
		if (GsetRunner.isActive()) {
			GsetRunner.stop();
			return;
		}
		String why = GsetRunner.start();
		problem = why == null ? "" : why;
		scroll = 0;
		if (why == null) minecraft.gui.setScreen(null);
	}

	private void show(Page next) {
		page = next;
		scroll = 0;
		problem = "";
		copied = false;
		look();
	}

	private int listTop() {
		return top + HEADER + 4;
	}

	private int listBottom() {
		return top + windowHeight - 6;
	}

	private void list(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		List<Row> rows = rows();
		int x = left + SIDE + 6;
		int rowWidth = windowWidth - SIDE - 16;
		contentHeight = rows.stream().mapToInt(row -> height(row, rowWidth) + GAP).sum();
		scroll = Math.clamp(scroll, 0, mostScroll());
		graphics.enableScissor(x, listTop(), left + windowWidth - 2, listBottom());
		int y = listTop() - (int) scroll;
		for (Row row : rows) {
			int rowHeight = height(row, rowWidth);
			if (y + rowHeight >= listTop() && y <= listBottom()) draw(graphics, row, x, y, rowWidth, rowHeight, mouseX, mouseY);
			y += rowHeight + GAP;
		}
		graphics.disableScissor();
		if (mostScroll() <= 0) return;
		int track = listBottom() - listTop();
		int thumb = Math.max(14, track * track / contentHeight);
		int at = listTop() + (int) ((track - thumb) * scroll / mostScroll());
		graphics.fill(left + windowWidth - 7, at, left + windowWidth - 5, at + thumb, OFF);
	}

	private int height(Row row, int rowWidth) {
		if (row.help().isEmpty()) return 15;
		return ROW + HELP_LINE * (Math.min(helpLines(), font.split(Component.literal(row.help()), textWidth(row, rowWidth)).size()) - 1);
	}

	/** The log is there to be read. */
	private static int helpLines() {
		return page == Page.LOG ? LOG_LINES : HELP_LINES;
	}

	/** What the switch or the text on the right takes. */
	private int valueWidth(Row row) {
		return row.on() != null ? 20 : font.width(row.value());
	}

	private int textWidth(Row row, int rowWidth) {
		return rowWidth - valueWidth(row) - 24;
	}

	private void draw(GuiGraphicsExtractor graphics, Row row, int x, int y, int rowWidth, int rowHeight, int mouseX, int mouseY) {
		boolean hot = row.click() != null && isInList(mouseX, mouseY) && isOver(mouseX, mouseY, x, y, rowWidth, rowHeight);
		graphics.fill(x, y, x + rowWidth, y + rowHeight, hot ? CARD_HOT : CARD);
		if (row.value().equals("chosen")) graphics.fill(x, y, x + 2, y + rowHeight, Panel.ACCENT);
		int right = x + rowWidth - 8;
		int valueWidth = valueWidth(row);
		if (row.on() != null) {
			int middle = y + rowHeight / 2;
			graphics.fill(right - 20, middle - 5, right, middle + 5, row.on() ? Panel.ACCENT : OFF);
			int knob = row.on() ? right - 9 : right - 19;
			graphics.fill(knob, middle - 4, knob + 8, middle + 4, Panel.TEXT);
		} else {
			graphics.text(font, row.value(), right - valueWidth, y + (rowHeight - 8) / 2, row.color());
		}
		int textWidth = textWidth(row, rowWidth);
		graphics.text(font, shorten(row.name(), textWidth), x + 6, y + (row.help().isEmpty() ? 4 : 3), row.name().equals("Needs you") || row.color() == OFF ? row.color() : Panel.TEXT);
		List<FormattedCharSequence> help = font.split(Component.literal(row.help()), textWidth);
		for (int line = 0; line < Math.min(helpLines(), help.size()); line++) graphics.text(font, help.get(line), x + 6, y + 13 + line * HELP_LINE, Panel.DIM);
		if (row.click() != null) zones.add(new Zone(x, Math.max(y, listTop()), rowWidth, Math.min(y + rowHeight, listBottom()) - Math.max(y, listTop()), row.click()));
	}

	private String shorten(String text, int most) {
		return font.width(text) <= most ? text : font.plainSubstrByWidth(text, Math.max(0, most - font.width("..."))) + "...";
	}

	private int mostScroll() {
		return Math.max(0, contentHeight - GAP - (listBottom() - listTop()));
	}

	private boolean isInList(double x, double y) {
		return x >= left + SIDE && x < left + windowWidth && y >= listTop() && y < listBottom();
	}

	private static boolean isOver(double mouseX, double mouseY, int x, int y, int width, int height) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	private static boolean isRightClick(MouseButtonEvent event) {
		return event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		for (Zone zone : List.copyOf(zones)) {
			if (!zone.contains(event.x(), event.y())) continue;
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
			zone.action().accept(event);
			if (tracker.storage() != null) tracker.refresh();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
		scroll = Math.clamp(scroll - vertical * SCROLL_STEP, 0, mostScroll());
		return true;
	}
}
