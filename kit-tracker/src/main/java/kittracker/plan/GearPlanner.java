package kittracker.plan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Turns wanted gear into finished pieces in storage, half-finished ones to add to, and new ones. */
public final class GearPlanner {
	/** Gear someone put this on is real gear, so never suggest wiping it. */
	private static final String MENDING = "minecraft:mending";

	/**
	 * One batch of identical anvil jobs.
	 *
	 * @param start what to begin with
	 * @param owned whether it is in storage already
	 * @param wipe whether to grindstone it first
	 * @param books what to add in order, null when nothing can make this without being too expensive
	 * @param upgrade whether it still needs a netherite upgrade
	 * @param needs what one piece uses up
	 */
	public record Job(Gear want, Gear start, boolean owned, boolean wipe, Anvil.Result books, boolean upgrade, int count, Map<String, Double> needs) {}

	/**
	 * @param have finished pieces in storage, by wanted gear
	 * @param jobs what to make for the rest
	 * @param demand books, XP, templates and fresh gear the jobs use
	 * @param unused gear in storage that nothing here needs
	 */
	public record Result(Map<Gear, Integer> have, List<Job> jobs, Map<String, Double> demand, Map<Gear, Integer> unused) {}

	private record Start(Gear gear, boolean wipe, Anvil.Result books, boolean upgrade) {
		int effort() {
			return (books == null ? 1000 : books.xp()) + (upgrade ? 1 : 0);
		}
	}

	private final GameData data;
	private final Map<String, Anvil.Result> solved = new HashMap<>();

	public GearPlanner(GameData data) {
		this.data = data;
	}

	/** @param wants how many of each piece */
	public Result plan(Map<Gear, Integer> wants, Map<Gear, Integer> stock) {
		Map<Gear, Integer> left = new LinkedHashMap<>(stock);
		Map<Gear, Integer> have = new LinkedHashMap<>();
		// Fussiest first, so a plain pickaxe does not use up the one with Fortune.
		List<Gear> order = wants.keySet().stream().sorted(Comparator.comparingInt((Gear gear) -> -gear.enchants().values().stream().mapToInt(level -> level).sum())).toList();
		for (Gear want : order) {
			List<Gear> done = left.keySet().stream().filter(gear -> gear.covers(want))
					.sorted(Comparator.comparingInt(gear -> gear.enchants().size())).toList();
			int found = 0;
			for (Gear gear : done) found += take(left, gear, wants.get(want) - found);
			have.put(want, found);
		}

		List<Job> jobs = new ArrayList<>();
		Map<String, Double> demand = new TreeMap<>();
		for (Gear want : order) {
			int missing = wants.get(want) - have.get(want);
			if (missing == 0 || want.enchants().isEmpty() && upgradeFrom(want.item()) == null) {
				if (missing > 0) demand.merge(want.item(), (double) missing, Double::sum);
				continue;
			}
			List<Start> starts = left.keySet().stream().map(gear -> start(gear, want)).filter(start -> start != null)
					.sorted(Comparator.comparingInt(Start::effort)).toList();
			for (Start start : starts) {
				int count = take(left, start.gear(), missing);
				missing -= count;
				if (count > 0) addJob(want, start, true, count, jobs, demand);
			}
			if (missing > 0) {
				String base = upgradeFrom(want.item()) == null ? want.item() : upgradeFrom(want.item());
				addJob(want, new Start(Gear.clean(base), false, books(Gear.clean(base), want), !base.equals(want.item())), false, missing, jobs, demand);
			}
		}
		left.values().removeIf(count -> count == 0);
		return new Result(have, jobs, demand, left);
	}

	private static int take(Map<Gear, Integer> left, Gear gear, int wanted) {
		int count = Math.min(wanted, left.get(gear));
		left.merge(gear, -count, Integer::sum);
		return count;
	}

	/** How to turn this piece into the wanted one, or null if it is no use. */
	private Start start(Gear gear, Gear want) {
		boolean upgrade = gear.item().equals(upgradeFrom(want.item()));
		if (!upgrade && !gear.item().equals(want.item())) return null;
		if (gear.fits(want)) {
			Anvil.Result books = books(gear, want);
			if (books != null) return new Start(gear, false, books, upgrade);
		}
		// A grindstone leaves curses on.
		if (gear.enchants().containsKey(MENDING) || gear.enchants().keySet().stream().anyMatch(data.enchantmentsIn("#minecraft:curse")::contains)) return null;
		return new Start(gear, true, books(Gear.clean(gear.item()), want), upgrade);
	}

	private static void addJob(Gear want, Start start, boolean owned, int count, List<Job> jobs, Map<String, Double> demand) {
		Map<String, Double> needs = new TreeMap<>();
		if (!owned) needs.put(start.gear().item(), 1.0);
		Gear from = start.wipe() ? Gear.clean(start.gear().item()) : start.gear();
		want.enchants().forEach((enchantment, level) -> {
			if (from.enchants().getOrDefault(enchantment, 0) < level) needs.put(Keys.book(enchantment, level), 1.0);
		});
		if (start.books() != null && start.books().xp() > 0) needs.put(Keys.XP, (double) start.books().xp());
		if (start.upgrade()) {
			needs.put("minecraft:netherite_ingot", 1.0);
			needs.put("minecraft:netherite_upgrade_smithing_template", 1.0);
		}
		needs.forEach((key, amount) -> demand.merge(key, amount * count, Double::sum));
		jobs.add(new Job(want, start.gear(), owned, start.wipe(), start.books(), start.upgrade(), count, needs));
	}

	private Anvil.Result books(Gear from, Gear want) {
		List<Anvil.Book> books = new ArrayList<>();
		new TreeMap<>(want.enchants()).forEach((enchantment, level) -> {
			if (from.enchants().getOrDefault(enchantment, 0) < level) {
				books.add(new Anvil.Book(Keys.book(enchantment, level), Math.max(1, anvilCost(enchantment) / 2) * level));
			}
		});
		return solved.computeIfAbsent(from.penalty() + "|" + books, key -> Anvil.solve(books, from.penalty()));
	}

	private int anvilCost(String enchantment) {
		var json = data.enchantments.get(enchantment.replaceFirst("^minecraft:", ""));
		return json == null ? 1 : json.get("anvil_cost").getAsInt();
	}

	/** The diamond version of netherite gear, or null for anything else. */
	private String upgradeFrom(String item) {
		var recipe = data.recipes.get(item.replaceFirst("^minecraft:", "") + "_smithing");
		return recipe != null && recipe.get("type").getAsString().equals("minecraft:smithing_transform") ? recipe.get("base").getAsString() : null;
	}
}
