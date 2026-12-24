package kitautopilot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import kittracker.Offer;
import kittracker.Things;
import kittracker.Tracker;
import kittracker.plan.GearPlanner.Job;
import kittracker.plan.KitPlan;
import kittracker.plan.Keys;
import kittracker.plan.Method;
import kittracker.plan.Planner.Step;
import kittracker.plan.Thing;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Crafts what the kits still need from what the player carries, as soon as a crafting table opens. */
final class Crafter {
	private static final String NAME = "Auto Crafter";
	private static final int CELLS = 9;
	private static final int RESULT_TIMEOUT = 40;

	/** @param cells the item for each cell, empty for none */
	private record Craft(Step step, List<String> cells, int times) {}

	private final Config config;
	private final Clicks clicks;
	private boolean sneaking;
	private CraftingMenu menu;
	private CraftingMenu finished;
	private Craft current;
	private int waited;
	/** What the last craft made, counted once the server has sent it. */
	private String output = "";
	private int before;
	private String problem = "";
	private final Map<String, Integer> made = new LinkedHashMap<>();
	/** Recipes this server does not have. */
	private final Set<String> refused = new HashSet<>();

	Crafter(Config config, Clicks clicks) {
		this.config = config;
		this.clicks = clicks;
	}

	void clicked(boolean sneaking) {
		this.sneaking = sneaking;
	}

	void stop() {
		menu = null;
		finished = null;
		current = null;
		refused.clear();
	}

	void tick(LocalPlayer player) {
		if (!(player.containerMenu instanceof CraftingMenu open) || open == finished) return;
		if (open != menu) {
			menu = open;
			current = null;
			output = "";
			made.clear();
			if (!config.crafter || sneaking || next() == null) {
				finished = open;
				return;
			}
			clicks.sync();
			return;
		}
		if (!clicks.ready()) return;
		if (!output.isEmpty()) {
			int more = count(output) - before;
			if (more > 0) made.merge(output, more, Integer::sum);
			output = "";
		}
		if (current != null) {
			take();
			return;
		}
		if (menu.getInputGridSlots().stream().anyMatch(Slot::hasItem) || !menu.getCarried().isEmpty()) {
			// The player started something of their own.
			finished = menu;
			return;
		}
		current = next();
		if (current == null) {
			done(player);
			return;
		}
		waited = 0;
		place(current);
		clicks.sync();
	}

	private void done(LocalPlayer player) {
		finished = menu;
		List<String> message = new ArrayList<>();
		made.forEach((key, count) -> message.add("+" + count + " " + KitAutopilot.name(key)));
		if (!problem.isEmpty()) message.add(problem);
		if (!message.isEmpty()) KitAutopilot.say(NAME, String.join(", ", message));
		if (!made.isEmpty()) player.closeContainer();
	}

	/** The next thing to craft, raw materials first, or null. */
	private Craft next() {
		Tracker tracker = KitAutopilot.tracker();
		tracker.refresh();
		problem = "";
		if (!tracker.settings().countInventory) {
			problem = "switch on Count inventory in the Storage tab first";
			return null;
		}
		Map<String, Double> needs = needsOfKits(tracker);
		Map<String, Integer> carried = new HashMap<>();
		for (Slot slot : Slots.carried(menu)) if (slot.hasItem() && usable(slot.getItem())) carried.merge(Offer.key(slot.getItem()), slot.getItem().getCount(), Integer::sum);
		for (Step step : tracker.plan().steps()) {
			if (step.method().kind() != Method.Kind.CRAFT || refused.contains(step.output())) continue;
			List<String> grid = tracker.methods().grid(step.method());
			double missing = Math.min(step.missing(), needs.getOrDefault(step.output(), 0.0) - step.have());
			int times = (int) Math.ceil(missing / step.method().count() - 1e-9);
			if (grid == null || times <= 0) continue;
			Craft craft = fill(step, grid, times, carried);
			if (craft == null) continue;
			ItemStack result = Things.icon(step.output(), tracker.registries());
			int room = (int) Slots.carried(menu).stream().filter(slot -> !slot.hasItem()).count();
			int fits = room * result.getMaxStackSize() / (int) step.method().count();
			if (fits == 0) {
				problem = "no room for " + KitAutopilot.name(step.output());
				continue;
			}
			return new Craft(step, craft.cells(), Math.min(craft.times(), fits));
		}
		return null;
	}

	/** What the kits use, without the part of the plan that only makes things to sell. */
	private static Map<String, Double> needsOfKits(Tracker tracker) {
		KitPlan plan = tracker.plan();
		Map<String, Double> needs = new HashMap<>();
		plan.lines().forEach((thing, line) -> {
			if (thing instanceof Thing.Plain(String key)) needs.merge(key, (double) line.need(), Double::sum);
		});
		for (Job job : plan.jobs()) job.needs().forEach((key, count) -> needs.merge(key, count * job.count(), Double::sum));
		for (Step step : plan.steps().reversed()) {
			for (String key : List.copyOf(needs.keySet())) {
				if (Keys.isChoice(key) && tracker.methods().members(key).contains(step.output())) needs.merge(step.output(), needs.get(key), Double::sum);
			}
			if (step.method().kind() == Method.Kind.SELL) continue;
			double missing = needs.getOrDefault(step.output(), 0.0) - step.have();
			double times = Math.min(step.times(), Math.ceil(missing / step.method().count()));
			if (times > 0) step.method().inputs().forEach((input, count) -> needs.merge(input, count * times, Double::sum));
		}
		return needs;
	}

	/** Damaged, enchanted and named items are never used up. */
	private static boolean usable(ItemStack stack) {
		return !stack.isDamaged() && !stack.isEnchanted() && !stack.has(DataComponents.CUSTOM_NAME) && Things.inside(stack).findAny().isEmpty();
	}

	/** Picks an item for every cell and how often it can be crafted, or null when something is not carried. */
	private Craft fill(Step step, List<String> grid, int times, Map<String, Integer> carried) {
		Map<String, Long> cellsOf = new LinkedHashMap<>();
		grid.stream().filter(cell -> !cell.isEmpty()).forEach(cell -> cellsOf.merge(cell, 1L, Long::sum));
		Map<String, String> picked = new HashMap<>();
		Map<String, Integer> left = new HashMap<>(carried);
		Map<String, Long> perCraft = new HashMap<>();
		for (Map.Entry<String, Long> cell : cellsOf.entrySet()) {
			List<String> options = Keys.isChoice(cell.getKey()) ? KitAutopilot.tracker().methods().members(cell.getKey()) : List.of(cell.getKey());
			String best = options.stream().max((a, b) -> Integer.compare(left.getOrDefault(a, 0), left.getOrDefault(b, 0))).orElse("");
			if (left.getOrDefault(best, 0) < cell.getValue()) return null;
			picked.put(cell.getKey(), best);
			perCraft.merge(best, cell.getValue(), Long::sum);
			left.merge(best, (int) -cell.getValue(), Integer::sum);
		}
		for (Map.Entry<String, Long> used : perCraft.entrySet()) {
			times = (int) Math.min(times, carried.get(used.getKey()) / used.getValue());
			times = Math.min(times, Things.icon(used.getKey(), KitAutopilot.tracker().registries()).getMaxStackSize());
		}
		return times <= 0 ? null : new Craft(step, grid.stream().map(cell -> cell.isEmpty() ? "" : picked.get(cell)).toList(), times);
	}

	private void place(Craft craft) {
		Map<String, List<Slot>> targets = new LinkedHashMap<>();
		for (int cell = 0; cell < CELLS; cell++) if (!craft.cells().get(cell).isEmpty()) targets.computeIfAbsent(craft.cells().get(cell), any -> new ArrayList<>()).add(menu.getInputGridSlots().get(cell));
		targets.forEach((key, slots) -> spread(key, slots, craft.times()));
	}

	/** Puts this many of an item in each slot, by dragging whole stacks where possible. */
	private void spread(String key, List<Slot> targets, int each) {
		int left = each;
		while (left > 0) {
			Slot from = Slots.with(Slots.carried(menu), stack -> Offer.key(stack).equals(key) && usable(stack)).max((a, b) -> Integer.compare(a.getItem().getCount(), b.getItem().getCount())).orElse(null);
			if (from == null) return;
			int stack = from.getItem().getCount();
			int share = stack / targets.size();
			if (share == 0) {
				// Small stacks, such as four stacks of two, go in one cell at a time.
				for (Slot target : targets) {
					int missing = each - target.getItem().getCount();
					while (missing > 0) {
						Slot small = Slots.find(Slots.carried(menu), any -> Offer.key(any).equals(key) && usable(any));
						if (small == null) return;
						int part = Math.min(missing, small.getItem().getCount());
						clicks.movePart(small, target, part);
						missing -= part;
					}
				}
				return;
			}
			clicks.leftClick(from);
			if (share <= left) {
				clicks.drag(targets);
				left -= share;
			} else {
				int extra = stack - left * targets.size();
				if (extra < left * targets.size()) {
					clicks.rightClick(from, extra);
					clicks.drag(targets);
				} else {
					for (Slot target : targets) clicks.rightClick(target, left);
				}
				left = 0;
			}
			if (!menu.getCarried().isEmpty()) clicks.leftClick(from);
		}
	}

	/** The server works out what comes out, so this waits for it. */
	private void take() {
		Slot result = menu.getResultSlot();
		if (!result.hasItem() && ++waited < RESULT_TIMEOUT) return;
		String wanted = current.step().output();
		if (result.hasItem() && Offer.key(result.getItem()).equals(wanted)) {
			output = wanted;
			before = count(wanted);
			clicks.move(result);
		} else {
			refused.add(wanted);
			for (Slot slot : menu.getInputGridSlots()) if (slot.hasItem()) clicks.move(slot);
		}
		clicks.sync();
		current = null;
	}

	private int count(String key) {
		return Slots.count(Slots.carried(menu), Slots.key(key));
	}
}
