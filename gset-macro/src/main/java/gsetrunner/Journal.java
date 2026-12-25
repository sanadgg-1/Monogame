package gsetrunner;

import grindworker.GrindWorker;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

/**
 * Writes down everything a run does: the setup, every step with its result, what is in the bag, trades and errors. The file
 * is there to be sent to somebody who looks for what went wrong. So places are written as steps from the middle of the hall,
 * and neither the server nor the player's name is in it.
 */
final class Journal {
	private static final Path FOLDER = FabricLoader.getInstance().getGameDir().resolve("gset-macro-logs");
	private static final String ENDING = ".txt";
	private static final int KEPT = 10;
	/** A run of many hours. After that only what goes wrong is written. */
	private static final long MOST_CHARS = 12_000_000;
	/** What still fits in the clipboard and in a message. The beginning and the end say the most. */
	private static final int COPIED_HEAD = 30_000;
	private static final int COPIED_TAIL = 170_000;
	private static final int SHOWN = 14;
	private static final int MOST_ITEMS = 14;
	/** Loggers of the mods that work for the run. */
	private static final Set<String> OURS = Set.of(Run.NAME, "Grind Worker", "Kit Autopilot", "Kit Tracker", "sticktrader", "Auto Replant", "Baritone");
	private static final Pattern OUR_CODE = Pattern.compile("(gsetrunner|grindworker|kitautopilot|kittracker|sticktrader|autoreplant|baritone)\\.");
	/** Other mods may say the same thing all the time. */
	private static final int MOST_ALIKE = 3;
	private static final Pattern ADDRESS = Pattern.compile("(?<=/)\\d{1,3}(?:\\.\\d{1,3}){3}(?::\\d+)?\\b|\\b\\d{1,3}(?:\\.\\d{1,3}){3}:\\d+\\b");
	private static final Pattern BLOCK = Pattern.compile("(?:BlockPos\\{x=|MutableBlockPos\\{x=)?(-?\\d+), (?:y=)?(-?\\d+), (?:z=)?(-?\\d+)\\}?");
	private static final Pattern POINT = Pattern.compile("\\(?(-?\\d+\\.\\d+), (-?\\d+\\.\\d+), (-?\\d+\\.\\d+)\\)?");

	private static final Deque<String> LAST = new ArrayDeque<>();
	private static Path file;

	private final Minecraft client = Minecraft.getInstance();
	private final BlockPos origin;
	private final long begun = System.nanoTime();
	private final Tap tap = new Tap();
	private BufferedWriter out;
	private long written;
	private final String player;
	private final String server;

	private record Spent(int times, double seconds, double longest) {
		Spent and(double more) {
			return new Spent(times + 1, seconds + more, Math.max(longest, more));
		}
	}

	private final Map<String, Spent> spent = new LinkedHashMap<>();
	/** How often others said the same thing. They may do that on any thread. */
	private final Map<String, Integer> complaints = new ConcurrentHashMap<>();
	private final String home = System.getProperty("user.home", "");
	private String kind = "";
	private long stepBegun;

	/** @param origin where all places are counted from */
	Journal(BlockPos origin) {
		this.origin = origin;
		player = client.player.getName().getString();
		server = client.getCurrentServer() == null ? "" : client.getCurrentServer().ip;
		try {
			Files.createDirectories(FOLDER);
			file = FOLDER.resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ENDING);
			out = Files.newBufferedWriter(file);
			tidy();
		} catch (IOException e) {
			GsetRunner.LOGGER.warn("Can't write a log", e);
		}
		LAST.clear();
		if (LogManager.getRootLogger() instanceof Logger root) {
			tap.start();
			root.addAppender(tap);
		}
	}

	private static List<Path> files() throws IOException {
		if (!Files.isDirectory(FOLDER)) return List.of();
		try (Stream<Path> files = Files.list(FOLDER)) {
			return files.filter(any -> any.getFileName().toString().endsWith(ENDING)).sorted(Comparator.comparing(Path::getFileName).reversed()).toList();
		}
	}

	private static void tidy() throws IOException {
		for (Path old : files().stream().skip(KEPT).toList()) Files.deleteIfExists(old);
	}

	// Writing

	/** What somebody needs to know before the first step. */
	void begin(Config settings, Map<Spot, Config.Place> places) {
		var loader = FabricLoader.getInstance();
		line("GSET Macro log, " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
		line("Places are written as steps from the middle of your villagers: (east, up, south). The server's address and your name are left out.");
		line("");
		line("Macro: " + settings.macro.title + (settings.macro == Config.Macro.BOTH ? settings.panes ? ", emeralds from glass panes" : ", emeralds from trees" + (GrindWorker.config().treePlugin ? ", insta mine" : ", vanilla") : ""));
		line("Game: Minecraft " + version("minecraft") + ", Fabric Loader " + version("fabricloader") + ", Fabric API " + version("fabric-api") + ", Java " + System.getProperty("java.version") + " on " + System.getProperty("os.name"));
		line("Server: " + (client.getSingleplayerServer() != null ? "singleplayer" : "multiplayer, " + client.getConnection().serverBrand()) + ", ping " + ping() + " ms, " + client.level.dimension().identifier());
		line("Path finder: " + GrindWorker.pathFinder());
		line("Mods: " + loader.getAllMods().stream().filter(mod -> !mod.getMetadata().getId().startsWith("fabric-") || mod.getMetadata().getId().equals("fabric-api")).map(mod -> mod.getMetadata().getId() + " " + mod.getMetadata().getVersion().getFriendlyString()).sorted().collect(Collectors.joining(", ")));
		line("Settings: " + fields(settings));
		line("Grind Worker: " + fields(GrindWorker.config()));
		places.forEach((spot, place) -> line("Place: " + spot.title + " at " + place.pos().toShortString() + ", " + (client.level.isLoaded(place.pos()) ? client.level.getBlockState(place.pos()).getBlock().getName().getString() : "not in sight")));
		line("");
	}

	private static String version(String mod) {
		return FabricLoader.getInstance().getModContainer(mod).map(any -> any.getMetadata().getVersion().getFriendlyString()).orElse("none");
	}

	private int ping() {
		var info = client.getConnection().getPlayerInfo(client.player.getUUID());
		return info == null ? 0 : info.getLatency();
	}

	/** Numbers and switches. The rest may be private, such as the names of friends. */
	private static String fields(Object config) {
		List<String> values = new ArrayList<>();
		for (Field field : config.getClass().getFields()) {
			if (Modifier.isStatic(field.getModifiers()) || !(field.getType().isPrimitive() || field.getType().isEnum())) continue;
			try {
				values.add(field.getName() + " " + field.get(config));
			} catch (IllegalAccessException e) {
				// It can't be read, so it is not worth much here.
			}
		}
		return String.join(", ", values);
	}

	/** A step begins. @param kind what is alike, for the times at the end */
	void step(String kind, String what) {
		this.kind = kind;
		stepBegun = System.nanoTime();
		write("> " + kind + ": " + what);
	}

	void stepDone(boolean good, String result) {
		double seconds = (System.nanoTime() - stepBegun) / 1e9;
		spent.merge(kind, new Spent(1, seconds, seconds), (old, one) -> old.and(seconds));
		write((good ? "< ok, " : "< FAILED, ") + String.format(Locale.ROOT, "%.1f s: ", seconds) + result);
	}

	void note(String text) {
		write("  " + text);
	}

	/** Where the player is and what they have. */
	void state(String doing) {
		LocalPlayer player = client.player;
		if (player == null || client.level == null) return;
		Map<String, Integer> bag = new LinkedHashMap<>();
		int free = 0;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			if (stack.isEmpty()) free++;
			else bag.merge(stack.getItem().getName(stack).getString(), stack.getCount(), Integer::sum);
		}
		String items = bag.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(MOST_ITEMS).map(entry -> entry.getValue() + " " + entry.getKey()).collect(Collectors.joining(", "));
		write(String.format(Locale.ROOT, "  %s. At (%.2f, %.2f, %.2f), looks %.0f/%.0f%s, health %.0f, food %d, level %d, ping %d, %d slots free. Bag: %s", doing.isEmpty() ? "State" : doing, player.getX(), player.getY(), player.getZ(), player.getYRot() % 360, player.getXRot(),
				client.gui.screen() == null ? "" : ", open: " + client.gui.screen().getClass().getSimpleName(), player.getHealth(), player.getFoodData().getFoodLevel(), player.experienceLevel, ping(), free, items.isEmpty() ? "empty" : items));
	}

	void close(String result) {
		if (LogManager.getRootLogger() instanceof Logger root) root.removeAppender(tap);
		tap.stop();
		write("The end: " + result);
		line("");
		line("Where the time went:");
		spent.entrySet().stream().sorted(Comparator.comparingDouble((Map.Entry<String, Spent> entry) -> entry.getValue().seconds()).reversed()).forEach(entry -> line(String.format(Locale.ROOT, "%8.1f s  %4d times, %.1f s each, %.1f s at most: %s",
				entry.getValue().seconds(), entry.getValue().times(), entry.getValue().seconds() / entry.getValue().times(), entry.getValue().longest(), entry.getKey())));
		synchronized (this) {
			if (out == null) return;
			try {
				out.close();
			} catch (IOException e) {
				GsetRunner.LOGGER.warn("Can't finish the log", e);
			}
			out = null;
		}
	}

	/** With the time since the run began. */
	private void write(String text) {
		long tenths = (System.nanoTime() - begun) / 100_000_000;
		line(String.format(Locale.ROOT, "%3d:%02d.%d %s", tenths / 600, tenths / 10 % 60, tenths % 10, text));
	}

	private synchronized void line(String text) {
		if (out == null) return;
		String clean = clean(text);
		written += clean.length() + 1;
		if (written > MOST_CHARS && !clean.contains("FAILED") && !clean.contains("ERROR") && !clean.contains("The end")) return;
		LAST.add(clean);
		if (LAST.size() > SHOWN) LAST.remove();
		try {
			out.write(clean);
			out.newLine();
			// The game may crash right after this.
			out.flush();
		} catch (IOException e) {
			out = null;
		}
	}

	/** Without what tells where the base is or who plays. */
	private String clean(String text) {
		if (!server.isEmpty()) text = text.replace(server, "<server>");
		if (!player.isEmpty()) text = text.replace(player, "<you>");
		// The folder often has the player's real name in it.
		if (home.length() > 1) text = text.replace(home, "<home>");
		text = ADDRESS.matcher(text).replaceAll("<address>");
		text = POINT.matcher(text).replaceAll(this::fromOrigin);
		return BLOCK.matcher(text).replaceAll(this::fromOrigin);
	}

	private String fromOrigin(MatchResult found) {
		try {
			boolean whole = !found.group(1).contains(".");
			double x = Double.parseDouble(found.group(1)) - origin.getX();
			double y = Double.parseDouble(found.group(2)) - origin.getY();
			double z = Double.parseDouble(found.group(3)) - origin.getZ();
			// Written so that it is not taken for a place again.
			return whole ? String.format(Locale.ROOT, "(%+d %+d %+d)", (long) x, (long) y, (long) z) : String.format(Locale.ROOT, "(%+.2f %+.2f %+.2f)", x, y, z);
		} catch (NumberFormatException e) {
			return "(?)";
		}
	}

	/** Hears what the game and the other mods write in their own log. */
	private final class Tap extends AbstractAppender {
		Tap() {
			super("GsetMacroLog", null, null, true, Property.EMPTY_ARRAY);
		}

		@Override
		public void append(LogEvent event) {
			String text = event.getMessage().getFormattedMessage();
			boolean ours = OURS.contains(event.getLoggerName());
			boolean said = text.startsWith("[CHAT] [" + Run.NAME + "]") || text.startsWith("[CHAT] [Baritone]");
			if (!ours && !said && (!event.getLevel().isMoreSpecificThan(Level.WARN) || complaints.merge(event.getLoggerName() + text, 1, Integer::sum) > MOST_ALIKE)) return;
			StringBuilder line = new StringBuilder("  ");
			if (event.getLevel().isMoreSpecificThan(Level.WARN)) line.append(event.getLevel()).append(' ');
			if (!said && !event.getLoggerName().equals(Run.NAME)) line.append('[').append(event.getLoggerName()).append("] ");
			line.append(said ? "Says: " + text.substring(text.indexOf(']', 7) + 2) : text);
			if (event.getThrown() != null) {
				StringWriter stack = new StringWriter();
				event.getThrown().printStackTrace(new PrintWriter(stack));
				// What has nothing to do with the macro is only named.
				if (ours || OUR_CODE.matcher(stack.toString()).find()) line.append('\n').append(stack.toString().stripTrailing());
				else line.append(": ").append(event.getThrown());
			}
			write(line.toString());
		}
	}

	// For the menu

	/** The newest one, or null. */
	static Path latest() {
		if (file != null && Files.exists(file)) return file;
		try {
			return files().stream().findFirst().orElse(null);
		} catch (IOException e) {
			return null;
		}
	}

	static Path folder() {
		return FOLDER;
	}

	/** The last lines, oldest first. */
	static List<String> last() {
		synchronized (LAST) {
			return List.copyOf(LAST);
		}
	}

	/** The newest one as text, without the middle when it is long. Null if there is none. */
	static String text() {
		Path latest = latest();
		if (latest == null) return null;
		try {
			String text = Files.readString(latest);
			if (text.length() <= COPIED_HEAD + COPIED_TAIL) return text;
			int cut = text.length() - COPIED_HEAD - COPIED_TAIL;
			return text.substring(0, COPIED_HEAD) + "\n\n... " + cut + " characters left out here. The whole file is " + latest.getFileName() + " ...\n\n" + text.substring(text.length() - COPIED_TAIL);
		} catch (IOException e) {
			return null;
		}
	}
}
