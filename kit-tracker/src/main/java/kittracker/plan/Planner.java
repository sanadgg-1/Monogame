package kittracker.plan;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import kittracker.plan.Method.Kind;

/**
 * Works out the quickest way to get everything on a list, using up what is already in storage.
 *
 * <p>First it finds the cheapest method for every item, counting the time its ingredients take. Then
 * it walks from the wanted items down to raw materials, adding up demand from everything that needs
 * an item before subtracting stock, so nothing in storage is counted twice.
 */
public final class Planner {
	private static final double UNKNOWN_SECONDS = 60;
	private static final double TINY = 1e-9;
	/** More than any other way takes, for what nobody is there to do. */
	private static final double LEFT_OVER_SECONDS = 1e6;

	/**
	 * @param times how often to do it
	 * @param need how many the whole plan uses
	 * @param have how many of those are in storage
	 * @param ready how often it can be done right now with what is in storage
	 */
	public record Step(Method method, double times, double need, double have, double ready) {
		public String output() {
			return method.output();
		}

		public double missing() {
			return need - have;
		}

		public double seconds() {
			return times * method.seconds();
		}
	}

	private final Methods methods;
	private final Map<String, String> chosen;
	private boolean realTimes;

	private final Map<String, Double> cost = new HashMap<>();
	private final Map<String, Method> best = new HashMap<>();
	private final Map<String, String> bestMember = new HashMap<>();
	private Map<String, Method> fixed = Map.of();
	private Map<String, String> fixedMember = Map.of();
	/** What has to be worked out after each item: its ingredients, or the options of a choice. */
	private final Map<String, Set<String>> next = new LinkedHashMap<>();
	/** Options of a choice that are made straight from something in stock, such as planks from any logs. */
	private final Map<String, Method> fromStock = new HashMap<>();
	/** How much of a choice in stock such options will use. */
	private final Map<String, Double> promised = new HashMap<>();

	/** @param chosen method ids the player picked, by output */
	public Planner(Methods methods, Map<String, String> chosen) {
		this.methods = methods;
		this.chosen = new HashMap<>(methods.usual());
		this.chosen.putAll(chosen);
	}

	/** Steps in the order to do them, raw materials first. Items fully covered by stock are left out. */
	public List<Step> plan(Map<String, Double> wants, Map<String, Double> stock) {
		chooseMethods(wants.keySet());
		link(wants.keySet(), stock);

		Map<String, Double> left = new HashMap<>(stock);
		Map<String, Double> demand = new HashMap<>(wants);
		Map<String, Step> steps = new LinkedHashMap<>();
		for (String key : fromWantsToRaw(wants.keySet())) {
			double need = demand.getOrDefault(key, 0.0);
			if (need < TINY) continue;
			if (Keys.isChoice(key)) {
				shareOut(key, need, left, demand);
				continue;
			}
			double have = Math.min(need, left.getOrDefault(key, 0.0));
			left.merge(key, -have, Double::sum);
			if (need - have < TINY) continue;

			Method method = best.get(key);
			double times = Math.ceil((need - have) / method.count() - TINY);
			method.inputs().forEach((input, amount) -> demand.merge(input, amount * times, Double::sum));
			steps.put(key, new Step(method, times, need, have, ready(method, times, stock)));
		}
		return groupByKind(steps);
	}

	/** Every way to get one item, quickest first, with rough seconds each including materials. */
	public Map<Method, Double> secondsEach(String key) {
		realTimes = true;
		List<Method> ways = methods.of(key);
		Set<String> wants = new LinkedHashSet<>(List.of(key));
		ways.forEach(method -> wants.addAll(method.inputs().keySet()));
		chooseMethods(wants);
		Map<Method, Double> sorted = new LinkedHashMap<>();
		ways.stream().sorted(Comparator.comparingDouble(this::costOf)).forEach(method -> sorted.put(method, costOf(method)));
		return sorted;
	}

	private double ready(Method method, double times, Map<String, Double> stock) {
		double ready = times;
		for (Map.Entry<String, Double> input : method.inputs().entrySet()) {
			double available = members(input.getKey()).stream().mapToDouble(item -> stock.getOrDefault(item, 0.0)).sum();
			ready = Math.min(ready, Math.floor(available / input.getValue() + TINY));
		}
		return ready;
	}

	private List<String> members(String key) {
		return Keys.isChoice(key) ? methods.members(key) : List.of(key);
	}

	/** Uses up any stocked member of a choice first, then what others can be made of, then asks for the quickest one. */
	private void shareOut(String choice, double need, Map<String, Double> left, Map<String, Double> demand) {
		for (String member : next.get(choice)) {
			double used = Math.min(need, left.getOrDefault(member, 0.0));
			if (used <= 0) continue;
			left.merge(member, -used, Double::sum);
			need -= used;
		}
		for (String member : next.get(choice)) {
			Method method = fromStock.get(member);
			if (method == null || need < TINY) continue;
			String input = method.inputs().keySet().iterator().next();
			double amount = method.inputs().get(input);
			double available = members(input).stream().mapToDouble(item -> left.getOrDefault(item, 0.0)).sum() - promised.getOrDefault(input, 0.0);
			double made = Math.min(need, Math.floor(available / amount + TINY) * method.count());
			if (made <= 0) continue;
			promised.merge(input, Math.ceil(made / method.count() - TINY) * amount, Double::sum);
			demand.merge(member, made, Double::sum);
			need -= made;
		}
		if (need > TINY) demand.merge(bestMember.get(choice), need, Double::sum);
	}

	// Choosing methods

	private void chooseMethods(Collection<String> wants) {
		fixed = Map.of();
		fixedMember = Map.of();
		// Settle where emeralds come from without spending any. Otherwise trades that buy and sell in
		// a circle look free.
		solve(List.of(Keys.EMERALD), method -> !method.inputs().containsKey(Keys.EMERALD));
		Map<String, Method> forEmeralds = new HashMap<>();
		Map<String, String> membersForEmeralds = new HashMap<>();
		collect(Keys.EMERALD, forEmeralds, membersForEmeralds);
		fixed = forEmeralds;
		fixedMember = membersForEmeralds;
		solve(wants, method -> true);
	}

	private void collect(String key, Map<String, Method> into, Map<String, String> membersInto) {
		if (Keys.isChoice(key)) {
			String member = bestMember.get(key);
			if (membersInto.putIfAbsent(key, member) == null) collect(member, into, membersInto);
			return;
		}
		Method method = best.get(key);
		if (into.putIfAbsent(key, method) == null) method.inputs().keySet().forEach(input -> collect(input, into, membersInto));
	}

	private void solve(Collection<String> wants, Predicate<Method> allowed) {
		cost.clear();
		best.clear();
		bestMember.clear();
		Set<String> ignoredPicks = new HashSet<>();
		Map<String, List<Method>> candidates = reachable(wants, allowed, ignoredPicks);
		lowerCosts(candidates);

		// Picks that need each other, such as diamonds from blocks and blocks from diamonds.
		for (String key : candidates.keySet()) if (!cost.containsKey(key) && chosen.containsKey(key)) ignoredPicks.add(key);
		if (!ignoredPicks.isEmpty()) {
			candidates = reachable(wants, allowed, ignoredPicks);
			lowerCosts(candidates);
		}

		// Whatever is left can only be made out of itself. The plan has to start somewhere, and loose
		// items make more sense than blocks of them.
		Set<String> loop = new LinkedHashSet<>(candidates.keySet());
		loop.removeIf(key -> Keys.isChoice(key));
		while (loop.removeIf(cost::containsKey) | !loop.isEmpty()) {
			String start = loop.stream().min(Comparator.comparing((String key) -> key.endsWith("_block"))).orElse(null);
			if (start == null) break;
			candidates.put(start, List.of(Method.gather(start, UNKNOWN_SECONDS, "Find or farm")));
			lowerCosts(candidates);
		}
	}

	/** Every item that could come up, with the methods to consider. Choices get no methods. */
	private Map<String, List<Method>> reachable(Collection<String> wants, Predicate<Method> allowed, Set<String> ignoredPicks) {
		Map<String, List<Method>> found = new LinkedHashMap<>();
		List<String> todo = new ArrayList<>(wants);
		todo.add(Keys.EMERALD);
		for (int i = 0; i < todo.size(); i++) {
			String key = todo.get(i);
			if (found.containsKey(key)) continue;
			if (Keys.isChoice(key)) {
				found.put(key, List.of());
				todo.addAll(options(key));
			} else {
				List<Method> usable = candidates(key, allowed, ignoredPicks);
				found.put(key, usable);
				usable.forEach(method -> todo.addAll(method.inputs().keySet()));
			}
		}
		return found;
	}

	private List<Method> candidates(String key, Predicate<Method> allowed, Set<String> ignoredPicks) {
		if (fixed.containsKey(key)) return List.of(fixed.get(key));
		List<Method> usable = methods.of(key).stream().filter(allowed).toList();
		if (!ignoredPicks.contains(key)) {
			List<Method> picked = usable.stream().filter(method -> method.id().equals(chosen.get(key))).toList();
			if (!picked.isEmpty()) return picked;
		}
		usable = usable.stream().filter(method -> !methods.isFarm(method)).toList();
		return usable.isEmpty() ? List.of(Method.gather(key, UNKNOWN_SECONDS, "Find or farm")) : usable;
	}

	private List<String> options(String choice) {
		if (fixedMember.containsKey(choice)) return List.of(fixedMember.get(choice));
		// Such as dyed shulker boxes, which nobody goes looking for when a plain one can be crafted.
		List<String> known = methods.members(choice).stream().filter(member -> !methods.of(member).isEmpty()).toList();
		return known.isEmpty() ? methods.members(choice) : known;
	}

	/** Keeps switching to cheaper methods until nothing changes, like finding shortest paths. */
	private void lowerCosts(Map<String, List<Method>> candidates) {
		boolean changed = true;
		while (changed) {
			changed = false;
			for (Map.Entry<String, List<Method>> entry : candidates.entrySet()) {
				String key = entry.getKey();
				if (Keys.isChoice(key)) {
					for (String member : options(key)) {
						if (improves(key, cost.getOrDefault(member, Double.MAX_VALUE)) && !leadsTo(member, key, new HashSet<>())) {
							cost.put(key, cost.get(member));
							bestMember.put(key, member);
							changed = true;
						}
					}
					continue;
				}
				for (Method method : entry.getValue()) {
					if (improves(key, costOf(method)) && method.inputs().keySet().stream().noneMatch(input -> leadsTo(input, key, new HashSet<>()))) {
						cost.put(key, costOf(method));
						best.put(key, method);
						changed = true;
					}
				}
			}
		}
	}

	private boolean improves(String key, double newCost) {
		return newCost < cost.getOrDefault(key, Double.MAX_VALUE) - TINY;
	}

	private double costOf(Method method) {
		double total = method.seconds();
		if (!realTimes && methods.isLeftOver(method)) total += LEFT_OVER_SECONDS;
		for (Map.Entry<String, Double> input : method.inputs().entrySet()) {
			Double each = cost.get(input.getKey());
			if (each == null) return Double.MAX_VALUE;
			total += each * input.getValue();
		}
		return total / method.count();
	}

	/** Whether getting {@code from} already relies on {@code target}. */
	private boolean leadsTo(String from, String target, Set<String> seen) {
		if (from.equals(target)) return true;
		if (!seen.add(from)) return false;
		for (String input : needs(from)) if (leadsTo(input, target, seen)) return true;
		return false;
	}

	private Collection<String> needs(String key) {
		if (Keys.isChoice(key)) return bestMember.containsKey(key) ? List.of(bestMember.get(key)) : List.of();
		return best.containsKey(key) ? best.get(key).inputs().keySet() : List.of();
	}

	// Ordering

	private void link(Collection<String> wants, Map<String, Double> stock) {
		next.clear();
		List<String> todo = new ArrayList<>(wants);
		for (int i = 0; i < todo.size(); i++) {
			String key = todo.get(i);
			if (next.containsKey(key)) continue;
			next.put(key, new LinkedHashSet<>(needs(key)));
			todo.addAll(needs(key));
		}
		linkStocked(stock);
		// Any stocked option of a choice will do, unless making that option needs the choice itself.
		for (String choice : next.keySet().stream().filter(Keys::isChoice).toList()) {
			for (String member : methods.members(choice)) {
				if (stock.getOrDefault(member, 0.0) > 0 && !linked(member, choice, new HashSet<>())) next.get(choice).add(member);
			}
		}
	}

	/** Planks can come from any logs in stock, not only from the wood that is quickest to get. */
	private void linkStocked(Map<String, Double> stock) {
		fromStock.clear();
		promised.clear();
		for (String choice : next.keySet().stream().filter(Keys::isChoice).toList()) {
			for (String member : methods.members(choice)) {
				for (Method method : methods.of(member)) {
					if (method.kind() != Kind.CRAFT || method.inputs().size() != 1 || member.equals(bestMember.get(choice))) continue;
					String input = method.inputs().keySet().iterator().next();
					if (!Keys.isChoice(input) || linked(input, choice, new HashSet<>())) continue;
					String most = methods.members(input).stream().max(Comparator.comparingDouble(item -> stock.getOrDefault(item, 0.0))).orElse("");
					if (stock.getOrDefault(most, 0.0) < 1) continue;
					fromStock.put(member, method);
					best.put(member, method);
					next.get(choice).add(member);
					next.put(member, new LinkedHashSet<>(List.of(input)));
					// Should something else use up the stock.
					bestMember.put(input, most);
					best.putIfAbsent(most, methods.of(most).stream().filter(way -> way.kind() == Kind.GATHER).findFirst().orElseGet(() -> Method.gather(most, UNKNOWN_SECONDS, "Find or farm")));
					next.put(input, new LinkedHashSet<>(List.of(most)));
					next.computeIfAbsent(most, any -> new LinkedHashSet<>(needs(any)));
					break;
				}
			}
		}
	}

	private boolean linked(String from, String target, Set<String> seen) {
		if (from.equals(target)) return true;
		if (!seen.add(from)) return false;
		for (String key : next.getOrDefault(from, Set.of())) if (linked(key, target, seen)) return true;
		return false;
	}

	/** Items sorted so that everything needing an item comes before it. */
	private List<String> fromWantsToRaw(Collection<String> wants) {
		Set<String> done = new LinkedHashSet<>();
		for (String want : wants) visit(want, done);
		List<String> order = new ArrayList<>(done);
		Collections.reverse(order);
		return order;
	}

	private void visit(String key, Set<String> done) {
		if (done.contains(key)) return;
		for (String input : next.getOrDefault(key, Set.of())) visit(input, done);
		done.add(key);
	}

	/**
	 * Sorts steps so that similar jobs sit together, without doing anything before it is possible. XP
	 * comes last, because the trades before it already give a lot.
	 */
	private List<Step> groupByKind(Map<String, Step> steps) {
		Map<String, Step> waiting = new LinkedHashMap<>(steps);
		List<Step> sorted = new ArrayList<>();
		Kind current = Kind.GATHER;
		while (!waiting.isEmpty()) {
			List<Step> possible = waiting.values().stream().filter(step -> !waitsFor(step.output(), waiting.keySet(), true)).toList();
			Kind same = current;
			Step pick = possible.stream().min(Comparator.comparing((Step step) -> step.output().equals(Keys.XP))
					.thenComparing(step -> step.method().kind() != same).thenComparing(step -> step.method().kind())).orElseThrow();
			current = pick.method().kind();
			sorted.add(pick);
			waiting.remove(pick.output());
		}
		return sorted;
	}

	private boolean waitsFor(String key, Set<String> waiting, boolean first) {
		if (!first && waiting.contains(key)) return true;
		if (!first && !Keys.isChoice(key)) return false;
		return next.getOrDefault(key, Set.of()).stream().anyMatch(input -> waitsFor(input, waiting, false));
	}
}
