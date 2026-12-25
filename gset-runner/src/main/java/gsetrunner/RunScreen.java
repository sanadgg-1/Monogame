package gsetrunner;

import grindworker.GrindWorker;
import grindworker.Lumberjack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import kittracker.gui.TrackerScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** The Run tab: the player's places, a few choices, and what the run needs from them. */
final class RunScreen extends TrackerScreen {
	private static final int ROW_HEIGHT = 34;
	private static final int HELP_LINES = 2;

	/** @param color of the value on the right */
	private record Row(String name, String help, String value, int color, Consumer<MouseButtonEvent> click) {}

	private final Config config = GsetRunner.config();
	private final Map<Spot, Config.Place> places = GsetRunner.places();
	/** What a click could not do. */
	private String problem = "";
	private Button start;

	RunScreen() {
		super("Gset Runner");
	}

	@Override
	protected void init() {
		super.init();
		listTop = 48;
		start = button(0, 0, 100, "", "Does everything the Plan tab lists: wood, trades, books, crafting, XP and the anvil. Press " + GsetRunner.keyName() + " or move to stop", this::startOrStop);
		footer(start);
		label();
	}

	private void label() {
		start.setMessage(Component.literal(GsetRunner.isRunning() ? "Stop" : "Start"));
	}

	private void startOrStop() {
		if (GsetRunner.isRunning()) {
			GrindWorker.worker().stop("");
		} else {
			String why = GsetRunner.start();
			problem = why == null ? "" : why;
			if (why == null) {
				minecraft.gui.setScreen(null);
				return;
			}
		}
		label();
	}

	@Override
	public void tick() {
		super.tick();
		label();
	}

	private List<Row> rows() {
		List<Row> rows = new ArrayList<>();
		for (String line : GsetRunner.needsYou()) rows.add(new Row("Needs you", line, "", YELLOW, click -> {}));
		for (Spot spot : Spot.values()) {
			Config.Place place = places.get(spot);
			rows.add(new Row(spot.title, place == null ? spot.help : spot.isChest() ? "Click to change it to the chest you look at. Right-click to forget" : "Click to change it to where you are now. Right-click to forget", place == null ? "set here" : place.pos().toShortString(), place == null ? spot == Spot.VILLAGERS ? RED : YELLOW : GREEN, click -> {
				if (isRightClick(click)) places.remove(spot);
				else set(spot);
				config.save();
			}));
		}
		String missing = GsetRunner.whyNoBaritone();
		boolean guided = GrindWorker.config().baritone;
		rows.add(new Row("Finds the way", missing != null ? missing + ". Click for the built-in path finder, which gets stuck more easily"
				: guided ? "Baritone walks, without breaking or placing blocks. Click for the built-in path finder" : "Click to have Baritone walk, which gets stuck less",
				missing != null ? "no Baritone" : guided ? "Baritone" : "built in", missing != null ? RED : guided ? GREEN : YELLOW, click -> {
			GrindWorker.config().baritone = !GrindWorker.config().baritone;
			GrindWorker.config().save();
		}));
		boolean plugin = GrindWorker.config().treePlugin;
		rows.add(new Row("Tree mining", plugin ? "For servers with a tree plugin: cuts the lowest log and collects everything that drops. Click to cut every log" : "Cuts every log. Click if your server fells the whole tree when you cut one log",
				Lumberjack.mode(GrindWorker.config()), plugin ? GREEN : WHITE, click -> {
			GrindWorker.config().treePlugin = !plugin;
			GrindWorker.config().save();
		}));
		rows.add(toggle("Wait for restocks", "Waits for sold out villagers and for trees when nothing else is left to do", config.waits, () -> config.waits = !config.waits));
		rows.add(toggle("XP before waiting", "Finishes the gear it has all books for before it waits. Off leaves the XP farm and the anvil for the very end", config.xpBeforeWaiting, () -> config.xpBeforeWaiting = !config.xpBeforeWaiting));
		rows.add(new Row("Size of the hall", "Uses villagers up to this many blocks from the middle. Click for more, right-click for less", config.hallRange + " blocks", WHITE, click -> {
			config.hallRange = Math.clamp(config.hallRange + (isRightClick(click) ? -8 : 8), 8, 64);
			config.save();
		}));
		return rows;
	}

	private Row toggle(String name, String help, boolean on, Runnable change) {
		return new Row(name, help, on ? "on" : "off", on ? GREEN : RED, click -> {
			change.run();
			config.save();
		});
	}

	private void set(Spot spot) {
		problem = "";
		var player = minecraft.player;
		BlockPos pos = BlockPos.containing(player.getX(), player.getY() + 0.2, player.getZ());
		if (spot.isChest()) {
			HitResult hit = player.pick(player.blockInteractionRange(), 1, false);
			if (!(hit instanceof BlockHitResult block) || !grindworker.Chests.isChest(minecraft.level.getBlockState(block.getBlockPos()))) {
				problem = "Look at the chest first, then open this again.";
				return;
			}
			pos = grindworker.Chests.main(minecraft.level, block.getBlockPos());
		}
		places.put(spot, new Config.Place(pos.getX(), pos.getY(), pos.getZ(), Mth.wrapDegrees(player.getYRot()), player.getXRot()));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		String status = GsetRunner.isRunning() ? GrindWorker.worker().status() : GrindWorker.worker().lastResult().startsWith("Gset run") ? GrindWorker.worker().lastResult() : "Show me your places once, then press Start";
		text(graphics, problem.isEmpty() ? status : problem, left, 32, panelWidth, problem.isEmpty() ? GREY : RED);
		List<Row> rows = rows();
		list(graphics, rows.size(), ROW_HEIGHT, mouseX, mouseY, (g, index, y, hovered) -> {
			Row row = rows.get(index);
			int right = left + panelWidth - 12;
			g.text(font, row.name(), left + 6, y + 4, WHITE);
			int textRight = right - Math.max(row.value().isEmpty() ? 0 : 56, font.width(row.value())) - 8;
			List<FormattedCharSequence> help = font.split(Component.literal(row.help()), textRight - left - 6);
			for (int line = 0; line < Math.min(HELP_LINES, help.size()); line++) g.text(font, help.get(line), left + 6, y + 14 + line * 9, row.name().equals("Needs you") ? YELLOW : GREY);
			rightText(g, row.value(), right, y + 12, row.color());
			zone(left, y, panelWidth - 8, ROW_HEIGHT, row.click());
		});
	}
}
