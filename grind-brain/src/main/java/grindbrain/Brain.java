package grindbrain;

import grindbrain.claude.Claude;
import grindbrain.claude.Talk;
import grindbrain.link.Jobs;
import grindbrain.link.Jobs.Target;
import grindbrain.link.Kits;
import grindbrain.link.Links;
import grindbrain.words.Names;
import grindbrain.words.Order;
import grindbrain.words.Order.Task;
import grindbrain.words.Parser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** Answers what it can by itself and hands the rest to Claude, if the player wants that. */
public final class Brain implements Talk.Listener {
	public enum Who { YOU, BRAIN, CLAUDE, PROBLEM }

	public record Entry(Who who, String text) {}

	private static final int MOST_ENTRIES = 200;
	private static final int MOST_LINES = 10;
	private static final int MOST_SPOTS = 6;
	/** How much of the talk without Claude it hears about later. */
	private static final int MOST_HISTORY = 1500;
	private static final String EXAMPLES = "- dig 100 blocks, come back and put everything away\n- chop 10 trees\n- what do I still need for 5 kits\n- where are my totems\n- take me to my pearls\n- save this place as base\n- stop";

	/** What the player is shown while the window is closed. */
	public interface Outside {
		void tell(Entry entry);

		/** A job began, so the window should not be in the way. */
		void started();
	}

	private final Minecraft client = Minecraft.getInstance();
	private final Links links;
	private final Config config;
	private final Claude claude;
	private final Talk talk;
	private final Outside outside;
	private final List<Entry> entries = new ArrayList<>();
	/** What was said and answered here since Claude was last asked. */
	private final StringBuilder unheard = new StringBuilder();

	Brain(Config config, Links links, Claude claude, Outside outside) {
		this.config = config;
		this.links = links;
		this.claude = claude;
		this.outside = outside;
		talk = new Talk(claude, Tools.RULES, new Tools(this, links).all(), client, this, () -> config.model, () -> config.effort);
	}

	public List<Entry> entries() {
		return entries;
	}

	public Config config() {
		return config;
	}

	public Claude claude() {
		return claude;
	}

	public Talk talk() {
		return talk;
	}

	/** Whether questions may go to Claude. */
	public boolean canAskClaude() {
		return config.askClaude && claude.key().isSet();
	}

	public void clear() {
		talk.reset();
		entries.clear();
		unheard.setLength(0);
	}

	// Talking

	private void add(Who who, String text) {
		Entry entry = new Entry(who, text);
		entries.add(entry);
		if (entries.size() > MOST_ENTRIES) entries.removeFirst();
		if (who != Who.YOU) outside.tell(entry);
	}

	/** Does or answers what the player typed. */
	public void hear(String line) {
		String text = line.strip();
		if (text.isEmpty()) return;
		add(Who.YOU, text);
		if (client.player == null) {
			add(Who.PROBLEM, "Join a world first.");
			return;
		}
		String said = text.toLowerCase(java.util.Locale.ROOT).replaceAll("[.!]+$", "");
		if (talk.question() != null && said.matches("y|yes|yeah|yep|ok|okay|sure|start|go|do it|yes please")) {
			talk.answer(true);
			return;
		}
		if (talk.question() != null && said.matches("n|no|nope|nah|don't|dont|no thanks")) {
			talk.answer(false);
			return;
		}
		if (said.startsWith("ask ")) {
			ask(text.substring(4).replaceFirst("(?i)^claude,?\\s+", ""));
			return;
		}
		Order order = Parser.parse(text);
		if (order instanceof Order.Unknown) {
			ask(text);
			return;
		}
		int before = entries.size();
		try {
			answer(order);
		} catch (Unable e) {
			add(Who.PROBLEM, e.getMessage());
		}
		String answers = entries.subList(Math.min(before, entries.size()), entries.size()).stream().map(Entry::text).collect(Collectors.joining("\n"));
		unheard.append("Player: ").append(text).append("\nMod: ").append(answers).append('\n');
		if (unheard.length() > MOST_HISTORY) unheard.delete(0, unheard.length() - MOST_HISTORY);
	}

	private void ask(String text) {
		if (!canAskClaude()) {
			add(Who.PROBLEM, "I don't know what you mean. I understand lines like these:\n" + EXAMPLES + "\nFor everything else I can ask Claude, if you " + (claude.key().isSet() ? "switch that on" : "add your own key") + " on the settings page.");
			return;
		}
		String now = Surroundings.now(client, links) + (unheard.isEmpty() ? "" : "\nAnswered by the mod itself since the last question:\n" + unheard);
		unheard.setLength(0);
		talk.ask(text, now);
	}

	@Override
	public void said(String text) {
		add(Who.CLAUDE, text);
	}

	@Override
	public void wentWrong(String text) {
		add(Who.PROBLEM, text);
	}

	@Override
	public void asks(String text) {
		add(Who.CLAUDE, text + "?");
	}

	// Answers

	/** Something that can't be done, with the reason. */
	static final class Unable extends IllegalArgumentException {
		Unable(String why) {
			super(why);
		}
	}

	private Kits kits() {
		if (links.kits == null) throw new Unable("That needs my mod Kit Tracker, which knows your chests and kits.");
		return links.kits;
	}

	/** Kit Tracker with a kit in it. */
	private Kits plan() {
		String problem = kits().problem();
		if (problem != null) throw new Unable(problem);
		return kits();
	}

	private Jobs jobs() {
		if (links.jobs == null) throw new Unable("That needs my mod Grind Worker, which does the jobs.");
		return links.jobs;
	}

	private void answer(Order order) {
		if (order instanceof Order.Work(List<Task> tasks)) {
			String started = start(tasks);
			add(Who.BRAIN, started);
			outside.started();
			return;
		}
		add(Who.BRAIN, switch (order) {
			case Order.Work work -> throw new IllegalStateException();
			case Order.Stop() -> stop();
			case Order.Status() -> status();
			case Order.Missing(int count, boolean more) -> plan().missing(count, more, MOST_LINES);
			case Order.Ready() -> plan().ready();
			case Order.Next() -> plan().next(5);
			case Order.TimeLeft() -> plan().timeLeft();
			case Order.Goal(int count) -> {
				if (count == 0) throw new Unable("The goal has to be at least 1 kit.");
				yield plan().setGoal(count);
			}
			case Order.HowToGet(String item) -> kits().waysToGet(item);
			case Order.Traders(String item) -> kits().traders(item);
			case Order.Where(String name) -> where(name);
			case Order.HowMany(String item) -> {
				Kits.Found found = kits().find(item);
				yield found == null ? none(item) : "You have " + found.what() + ":" + spots(found);
			}
			case Order.Show(String item) -> {
				if (kits().find(item) == null) throw new Unable(none(item));
				kits().show(item);
				yield "The nearest chests with " + item + " glow for a minute.";
			}
			case Order.Places() -> places();
			case Order.SavePlace(String name) -> save(name);
			case Order.Help() -> "Tell me what you want in plain words, such as:\n" + EXAMPLES;
			case Order.Unknown(String text) -> throw new IllegalStateException(text);
		});
	}

	private static String none(String item) {
		return "I know of no " + item + ". I only know your bag and the chests you opened since Kit Tracker is installed.";
	}

	private static String spots(Kits.Found found) {
		List<Kits.Spot> spots = found.spots();
		String text = spots.stream().limit(MOST_SPOTS).map(spot -> "\n- " + spot.count() + " " + spot.text()).collect(Collectors.joining());
		return text + (spots.size() > MOST_SPOTS ? "\nand " + (spots.size() - MOST_SPOTS) + " more places" : "");
	}

	private String where(String name) {
		Map<String, BlockPos> places = links.places();
		String same = places.keySet().stream().filter(place -> place.equalsIgnoreCase(name)).findFirst().orElse(null);
		if (same != null) return at(same, places.get(same));
		Kits.Found found = links.kits == null ? null : links.kits.find(name);
		if (found != null) {
			if (found.spots().stream().anyMatch(spot -> spot.pos() != null)) links.kits.show(name);
			return found.what() + ":" + spots(found);
		}
		String near = Names.find(name, places.keySet()).stream().findFirst().orElse(null);
		if (near != null) return at(near, places.get(near));
		String unknown = links.kits != null ? none(name) : "I know of no " + name + ". With my mod Kit Tracker I would know your chests.";
		throw new Unable(unknown + (links.hasPlaces() ? " There is no waypoint with that name either." : " With my mod Sanadian HUD I would know your waypoints."));
	}

	private String at(String name, BlockPos pos) {
		long blocks = Math.round(Math.sqrt(pos.distToCenterSqr(client.player.position())));
		return name + " is at " + spot(pos) + ", " + blocks + (blocks == 1 ? " block away." : " blocks away.");
	}

	private static String spot(BlockPos pos) {
		return pos.getX() + " " + pos.getY() + " " + pos.getZ();
	}

	/** All waypoints here, one per line. */
	String places() {
		if (!links.hasPlaces()) throw new Unable("That needs the waypoints of my mod Sanadian HUD.");
		Map<String, BlockPos> places = links.places();
		if (places.isEmpty()) return "There are no waypoints in this dimension yet. Say: save this place as base.";
		return "Waypoints here:" + places.entrySet().stream().limit(20).map(place -> "\n- " + at(place.getKey(), place.getValue()).replaceFirst("\\.$", "")).collect(Collectors.joining()) + (places.size() > 20 ? "\nand " + (places.size() - 20) + " more" : "");
	}

	String save(String name) {
		if (!links.savePlace(name)) throw new Unable("That needs the waypoints of my mod Sanadian HUD.");
		return "Saved " + (name.isEmpty() ? "this place" : name) + " at " + spot(client.player.blockPosition()) + ".";
	}

	// Jobs

	String stop() {
		boolean asked = talk.isBusy() || talk.question() != null;
		if (asked) talk.cancel();
		if (asked && (links.jobs == null || !links.jobs.isBusy())) return "Fine, I stopped asking Claude.";
		if (!jobs().isBusy()) return "Nothing is running.";
		jobs().stop();
		return "Stopped.";
	}

	String status() {
		if (jobs().isBusy()) return jobs().status() + ".";
		return "Nothing is running." + (jobs().lastResult().isEmpty() ? "" : " The last job: " + jobs().lastResult() + ".");
	}

	/** What these jobs are, or an exception that says why they can't be done. */
	String check(List<Task> tasks) {
		Jobs jobs = jobs();
		for (int i = 0; i < tasks.size(); i++) {
			if (tasks.get(i) instanceof Task.GoTo(String place)) target(place);
			boolean endless = tasks.get(i) instanceof Task.Farm(boolean keepsGoing) && keepsGoing || tasks.get(i) instanceof Task.Fish(int bites) && bites == 0;
			if (endless && i < tasks.size() - 1) throw new Unable((tasks.get(i) instanceof Task.Farm ? "Farming on and on" : "Fishing without a number") + " never ends, so the jobs after it would not start.");
		}
		return tasks.stream().map(jobs::filled).map(this::text).collect(Collectors.joining(", then "));
	}

	/** Starts these jobs. @return what the player reads */
	String start(List<Task> tasks) {
		String what = check(tasks);
		Map<String, Target> targets = new HashMap<>();
		for (Task task : tasks) if (task instanceof Task.GoTo(String place)) targets.put(place, target(place));
		String problem = jobs().start(tasks.stream().map(jobs()::filled).toList(), targets::get, client.player.blockPosition());
		if (problem != null) throw new Unable(problem);
		return "Started: " + what + ". Any movement key stops it.";
	}

	void started() {
		outside.started();
	}

	private Target target(String name) {
		Map<String, BlockPos> places = links.places();
		String known = places.keySet().stream().filter(place -> place.equalsIgnoreCase(name)).findFirst().orElse(null);
		if (known == null && name.equals("home")) known = places.keySet().stream().filter(place -> place.equalsIgnoreCase("base")).findFirst().orElse(null);
		if (known != null) return new Target(known, places.get(known), false);
		if (links.kits != null) {
			Kits.Found found = links.kits.find(name);
			Kits.Spot most = found == null ? null : found.spots().stream().filter(spot -> spot.pos() != null).findFirst().orElse(null);
			if (most != null) return new Target("the chest with " + name, most.pos(), true);
		}
		known = Names.find(name, places.keySet()).stream().findFirst().orElse(null);
		if (known != null) return new Target(known, places.get(known), false);
		throw new Unable("I don't know a place called " + name + "." + (links.hasPlaces() ? " Stand there once and say: save this place as " + name + "." : " Coordinates work too, such as: go to 100 64 -200."));
	}

	private String text(Task task) {
		return switch (task) {
			case Task.Tunnel(int blocks) -> "dig a tunnel of " + blocks + (blocks == 1 ? " block" : " blocks");
			case Task.Trees(int trees) -> "chop " + trees + (trees == 1 ? " tree" : " trees");
			case Task.Farm(boolean keepsGoing) -> keepsGoing ? "farm until you stop it" : "harvest the farm";
			case Task.Fish(int bites) -> bites == 0 ? "fish until you stop it" : "fish for " + bites + (bites == 1 ? " bite" : " bites");
			case Task.Mend() -> "mend your gear";
			case Task.Build() -> "build the schematic";
			case Task.PutAway() -> "put everything away";
			case Task.GoTo(String place) -> "go to " + target(place).label();
			case Task.GoToSpot(int x, Integer y, int z) -> "go to " + x + " " + (y == null ? "" : y + " ") + z;
			case Task.Back() -> "come back here";
		};
	}
}
