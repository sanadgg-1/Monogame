package kittracker.plan;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Finds the anvil order that costs the least XP for putting a set of books on one item. */
public final class Anvil {
	/** Anything dearer is refused as too expensive. */
	private static final int MAX_COST = 39;

	/**
	 * @param cost levels the book adds in an anvil: half its anvil cost, times its level
	 * @param penalty extra levels its past anvil uses add
	 */
	public record Book(String name, int cost, int penalty) {}

	/** A book, after adding these others to it in order. */
	public record Step(String book, List<Step> added) {
		@Override
		public String toString() {
			return added.isEmpty() ? book : "(" + book + " + " + added.stream().map(Step::toString).collect(Collectors.joining(" + ")) + ")";
		}
	}

	/** @param steps what to add to the item, in order */
	public record Result(int xp, int highestStep, List<Step> steps) {}

	/** @param steps what is added in order. Without an item, the first book is what the rest is added to. */
	private record State(int xp, int highestStep, List<Step> steps) {}

	private final List<Book> books;
	private final int itemPenalty;
	private final Map<Integer, Map<Integer, State>> withItem = new HashMap<>();
	private final Map<Integer, Map<Integer, State>> booksOnly = new HashMap<>();

	private Anvil(List<Book> books, int itemPenalty) {
		this.books = books;
		this.itemPenalty = itemPenalty;
	}

	/**
	 * @param itemPenalty the item's current prior work penalty, 0 for a clean item
	 * @return null when every order ends up too expensive
	 */
	public static Result solve(List<Book> books, int itemPenalty) {
		State best = null;
		for (State state : new Anvil(books, itemPenalty).best((1 << books.size()) - 1, true).values()) {
			if (best == null || state.xp() < best.xp()) best = state;
		}
		return best == null ? null : new Result(best.xp(), best.highestStep(), best.steps());
	}

	/** XP points needed to go from zero to this level. */
	public static int xpForLevel(int level) {
		if (level <= 16) return level * level + 6 * level;
		if (level <= 31) return (int) (2.5 * level * level - 40.5 * level + 360);
		return (int) (4.5 * level * level - 162.5 * level + 2220);
	}

	/** Cheapest way to combine these books, by the prior work penalty it leaves behind. */
	private Map<Integer, State> best(int mask, boolean item) {
		Map<Integer, Map<Integer, State>> cache = item ? withItem : booksOnly;
		Map<Integer, State> known = cache.get(mask);
		if (known != null) return known;

		Map<Integer, State> result = new HashMap<>();
		if (item && mask == 0) {
			result.put(itemPenalty, new State(0, 0, List.of()));
		} else if (!item && Integer.bitCount(mask) == 1) {
			Book book = books.get(Integer.numberOfTrailingZeros(mask));
			result.put(book.penalty(), new State(0, 0, List.of(new Step(book.name(), List.of()))));
		} else {
			// Every split into the left anvil slot (target) and the right one (added).
			for (int added = mask; added > 0; added = (added - 1) & mask) {
				int target = mask ^ added;
				if (!item && target == 0) continue;
				int price = 0;
				for (int i = 0; i < books.size(); i++) if ((added >> i & 1) == 1) price += books.get(i).cost();
				combine(best(target, item), best(added, false), price, item, result);
			}
		}
		cache.put(mask, result);
		return result;
	}

	private static void combine(Map<Integer, State> targets, Map<Integer, State> additions, int price, boolean item, Map<Integer, State> result) {
		targets.forEach((targetPenalty, target) -> additions.forEach((addedPenalty, added) -> {
			int cost = price + targetPenalty + addedPenalty;
			if (cost > MAX_COST) return;
			int xp = target.xp() + added.xp() + xpForLevel(cost);
			int penalty = Math.max(targetPenalty, addedPenalty) * 2 + 1;
			State known = result.get(penalty);
			if (known != null && known.xp() <= xp) return;

			List<Step> steps = new ArrayList<>(target.steps());
			steps.add(new Step(added.steps().getFirst().book(), added.steps().subList(1, added.steps().size())));
			result.put(penalty, new State(xp, Math.max(cost, Math.max(target.highestStep(), added.highestStep())), steps));
		}));
	}
}
