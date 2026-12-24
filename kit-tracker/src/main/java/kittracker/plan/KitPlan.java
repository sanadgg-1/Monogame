package kittracker.plan;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import kittracker.plan.GearPlanner.Job;
import kittracker.plan.Planner.Step;

/**
 * Progress towards a number of kits, and what to do next.
 *
 * @param lines how much of each thing in the kit there is
 * @param complete how many whole kits the stock makes
 * @param steps gathering, trading, crafting and brewing, in order
 * @param jobs anvil and smithing table work, after the steps
 * @param extra things needed besides the kits, such as an anvil to make them with
 */
public record KitPlan(Map<Thing, Line> lines, int complete, List<Step> steps, List<Job> jobs, Map<String, Double> extra) {
	public record Line(int need, int have) {}

	/** Without anything besides the kits. */
	public static KitPlan make(Map<Thing, Integer> perKit, int kits, Stock stock, GameData data, Methods methods, Map<String, String> chosen) {
		return make(perKit, kits, Map.of(), stock, data, methods, chosen);
	}

	/**
	 * @param perKit what one kit holds
	 * @param extra things needed besides
	 */
	public static KitPlan make(Map<Thing, Integer> perKit, int kits, Map<String, Double> extra, Stock stock, GameData data, Methods methods, Map<String, String> chosen) {
		Map<Gear, Integer> gear = new LinkedHashMap<>();
		Map<String, Double> wants = new LinkedHashMap<>();
		perKit.forEach((thing, count) -> {
			switch (thing) {
				case Thing.Plain(String key) -> wants.put(key, (double) count * kits);
				case Gear piece -> gear.put(piece, count * kits);
			}
		});

		GearPlanner.Result gearResult = new GearPlanner(data).plan(gear, stock.gear());
		Map<Thing, Line> lines = new LinkedHashMap<>();
		int complete = kits;
		for (Map.Entry<Thing, Integer> entry : perKit.entrySet()) {
			int need = entry.getValue() * kits;
			int have = switch (entry.getKey()) {
				case Thing.Plain(String key) -> (int) Math.min(need, inStock(key, stock.plain(), methods));
				case Gear piece -> gearResult.have().get(piece);
			};
			lines.put(entry.getKey(), new Line(need, have));
			complete = Math.min(complete, have / entry.getValue());
		}

		gearResult.demand().forEach((key, count) -> wants.merge(key, count, Double::sum));
		extra.forEach((key, count) -> wants.merge(key, count, Double::sum));
		Map<String, Double> loose = new HashMap<>(stock.plain());
		gearResult.unused().forEach((piece, count) -> {
			if (piece.enchants().isEmpty()) loose.merge(piece.item(), (double) count, Double::sum);
		});
		return new KitPlan(lines, complete, new Planner(methods, chosen).plan(wants, loose), gearResult.jobs(), Map.copyOf(extra));
	}

	/** How much of everything the kits use up, without the part of the plan that only makes things to sell. */
	public Map<String, Double> used(Methods methods) {
		Map<String, Double> needs = new HashMap<>(extra);
		lines.forEach((thing, line) -> {
			if (thing instanceof Thing.Plain(String key)) needs.merge(key, (double) line.need(), Double::sum);
		});
		for (Job job : jobs) job.needs().forEach((key, count) -> needs.merge(key, count * job.count(), Double::sum));
		for (Step step : steps.reversed()) {
			for (String key : List.copyOf(needs.keySet())) {
				if (Keys.isChoice(key) && methods.members(key).contains(step.output())) needs.merge(step.output(), needs.get(key), Double::sum);
			}
			if (step.method().kind() == Method.Kind.SELL) continue;
			double missing = needs.getOrDefault(step.output(), 0.0) - step.have();
			double times = Math.min(step.times(), Math.ceil(missing / step.method().count()));
			if (times > 0) step.method().inputs().forEach((input, count) -> needs.merge(input, count * times, Double::sum));
		}
		return needs;
	}

	/** Whether this holds everything for one kit. The box it is packed in does not have to be inside it. */
	public static boolean holdsKit(Map<Thing, Integer> perKit, Stock contents, GameData data, Methods methods) {
		Map<Gear, Integer> gear = new LinkedHashMap<>();
		for (Map.Entry<Thing, Integer> entry : perKit.entrySet()) {
			switch (entry.getKey()) {
				case Thing.Plain(String key) -> {
					if (!key.equals(Keys.SHULKER_BOX) && inStock(key, contents.plain(), methods) < entry.getValue()) return false;
				}
				case Gear piece -> gear.put(piece, entry.getValue());
			}
		}
		return new GearPlanner(data).plan(gear, contents.gear()).have().equals(gear);
	}

	/** How often a job can be done with what is in stock. */
	public static int ready(Job job, Map<String, Double> stock) {
		double ready = job.count();
		for (Map.Entry<String, Double> need : job.needs().entrySet()) {
			ready = Math.min(ready, Math.floor(stock.getOrDefault(need.getKey(), 0.0) / need.getValue()));
		}
		return job.books() == null ? 0 : (int) ready;
	}

	public double seconds() {
		return steps.stream().mapToDouble(Step::seconds).sum() + jobs.stream().mapToDouble(job -> 15.0 * job.count()).sum();
	}

	private static double inStock(String key, Map<String, Double> stock, Methods methods) {
		return (Keys.isChoice(key) ? methods.members(key) : List.of(key)).stream().mapToDouble(item -> stock.getOrDefault(item, 0.0)).sum();
	}
}
