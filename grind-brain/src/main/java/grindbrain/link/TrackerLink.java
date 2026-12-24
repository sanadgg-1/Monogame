package grindbrain.link;

import grindbrain.words.Names;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import kittracker.KitTracker;
import kittracker.Offer;
import kittracker.Place;
import kittracker.Things;
import kittracker.Tracker;
import kittracker.Trader;
import kittracker.gui.Text;
import kittracker.plan.GearPlanner.Job;
import kittracker.plan.Gear;
import kittracker.plan.Keys;
import kittracker.plan.KitPlan;
import kittracker.plan.Method;
import kittracker.plan.Planner.Step;
import kittracker.plan.Thing;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The real Kit Tracker. Only loaded when that mod is there. */
final class TrackerLink implements Kits {
	private static final int MOST_KITS = 1000;
	private static final int MOST_WAYS = 3;
	private static final int MOST_TRADERS = 6;

	private final Minecraft client = Minecraft.getInstance();
	/** Every item, potion and book that can be asked for, by what players call it. */
	private Map<String, String> keys;

	private Tracker tracker() {
		Tracker tracker = KitTracker.tracker();
		tracker.refresh();
		return tracker;
	}

	@Override
	public String problem() {
		Tracker tracker = KitTracker.tracker();
		if (tracker.storage() == null) return "Join a world first.";
		return tracker.kit().lines.isEmpty() ? "Your kit is empty. Open Kit Tracker and put items in it first." : null;
	}

	private String name(Thing thing) {
		return switch (thing) {
			case Thing.Plain(String key) -> name(key);
			case Gear gear -> name(gear.item());
		};
	}

	private String name(String key) {
		return Things.name(key, KitTracker.tracker().registries());
	}

	private static String kits(int count) {
		return Text.count(count, "kit");
	}

	// Kits

	@Override
	public String missing(int kits, boolean more, int most) {
		Tracker tracker = tracker();
		int wanted = Math.min(MOST_KITS, more ? done(tracker) + Math.max(1, kits) : kits == 0 ? tracker.kit().wanted : kits);
		KitPlan plan = plan(tracker, wanted);
		String title = kits(wanted) + " of " + tracker.kit().name;
		List<String> lines = plan.lines().entrySet().stream().filter(line -> line.getValue().have() < line.getValue().need()).map(line -> {
			KitPlan.Line count = line.getValue();
			return Text.number(count.need() - count.have()) + " " + name(line.getKey()) + (count.have() == 0 ? "" : " (you have " + Text.number(count.have()) + " of " + Text.number(count.need()) + ")");
		}).toList();
		if (lines.isEmpty()) return "Nothing. You have everything for " + title + ".";
		return "For " + title + " you still need:" + list(lines, most);
	}

	private static KitPlan plan(Tracker tracker, int kits) {
		return KitPlan.make(tracker.kit().contents(), kits, tracker.stock(), tracker.game(), tracker.methods(), tracker.settings().methods);
	}

	/** How many whole kits there are, also beyond the goal. */
	private static int done(Tracker tracker) {
		int wanted = tracker.kit().wanted;
		KitPlan plan = tracker.plan();
		while (plan.complete() >= wanted && wanted < MOST_KITS) {
			wanted = Math.min(MOST_KITS, wanted * 4);
			plan = plan(tracker, wanted);
		}
		return plan.complete();
	}

	private static String list(List<String> lines, int most) {
		// One more line is as long as saying that there is one more.
		int shown = lines.size() <= most + 1 ? lines.size() : most;
		return lines.stream().limit(shown).map(line -> "\n- " + line).collect(Collectors.joining()) + (shown < lines.size() ? "\nand " + (lines.size() - shown) + " more" : "");
	}

	@Override
	public String ready() {
		Tracker tracker = tracker();
		int done = done(tracker);
		int wanted = tracker.kit().wanted;
		String packed = tracker.packed() == 0 ? "" : ", and " + tracker.packed() + (tracker.packed() == 1 ? " is packed" : " are packed");
		return "You have everything for " + kits(done) + " of " + tracker.kit().name + packed + ". " + (done >= wanted ? "The goal of " + wanted + " is reached." : "The goal is " + wanted + ", the rest takes " + Text.time(tracker.plan().seconds()) + ".");
	}

	@Override
	public String next(int most) {
		KitPlan plan = tracker().plan();
		if (plan.steps().isEmpty() && plan.jobs().isEmpty()) return "Nothing. " + ready();
		List<String> now = new ArrayList<>();
		for (Step step : plan.steps()) if (step.method().inputs().isEmpty() || step.ready() >= 1) now.add(text(step));
		for (Job job : plan.jobs()) if (KitPlan.ready(job, KitTracker.tracker().stock().plain()) > 0) now.add(text(job));
		if (now.isEmpty()) plan.steps().forEach(step -> now.add(text(step)));
		return "You can do this now:" + list(now, most);
	}

	private String text(Step step) {
		Method method = step.method();
		String uses = method.inputs().entrySet().stream().map(input -> Text.number(input.getValue() * step.times()) + " " + name(input.getKey())).collect(Collectors.joining(", "));
		return Text.number(step.missing()) + " " + name(step.output()) + ": " + method.how() + (uses.isEmpty() ? "" : ", uses " + uses);
	}

	private String text(Job job) {
		return "Finish " + job.count() + " " + name(job.want().item()) + " at the anvil" + (job.upgrade() ? " and smithing table" : "");
	}

	@Override
	public String timeLeft() {
		KitPlan plan = tracker().plan();
		if (plan.steps().isEmpty() && plan.jobs().isEmpty()) return "You are done. " + ready();
		record Part(String what, double seconds) {}
		String slowest = plan.steps().stream().map(step -> new Part(name(step.output()), step.seconds())).sorted(Comparator.comparingDouble(part -> -part.seconds())).limit(3)
				.map(part -> part.what() + " (" + Text.time(part.seconds()) + ")").collect(Collectors.joining(", "));
		return "About " + Text.time(plan.seconds()) + " of work" + (slowest.isEmpty() ? "." : ". The most of it: " + slowest + ".");
	}

	@Override
	public String setGoal(int kits) {
		Tracker tracker = KitTracker.tracker();
		tracker.kit().wanted = Math.clamp(kits, 1, MOST_KITS);
		tracker.changed();
		return "The goal is now " + kits(tracker.kit().wanted) + " of " + tracker.kit().name + ". " + ready();
	}

	// Items

	private Map<String, String> keys() {
		if (keys != null) return keys;
		Map<String, String> found = new LinkedHashMap<>();
		BuiltInRegistries.ITEM.keySet().forEach(id -> found.putIfAbsent(name(id.toString()), id.toString()));
		BuiltInRegistries.POTION.keySet().forEach(potion -> {
			for (String item : List.of("minecraft:potion", "minecraft:splash_potion", "minecraft:lingering_potion", "minecraft:tipped_arrow")) {
				String key = Keys.potion(item, potion.toString());
				found.putIfAbsent(name(key), key);
			}
		});
		KitTracker.tracker().registries().lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(enchantment -> IntStream.rangeClosed(1, enchantment.value().getMaxLevel()).forEach(level -> {
			String key = Keys.book(enchantment.getRegisteredName(), level);
			found.putIfAbsent(name(key), key);
		}));
		keys = found;
		return found;
	}

	@Override
	public String waysToGet(String item) {
		Tracker tracker = tracker();
		// Of "mending" only the book can be got, and of "protection" the best one is meant.
		String name = Names.find(item, keys().keySet()).stream().filter(one -> !tracker.methods().of(keys().get(one)).isEmpty()).max(Comparator.<String>comparingInt(one -> -one.split(" ").length).thenComparing(Comparator.naturalOrder())).orElse(null);
		if (name == null) return "I don't know how to get " + item + ".";
		List<String> ways = tracker.waysToGet(keys().get(name)).entrySet().stream().limit(MOST_WAYS).map(way -> {
			Method method = way.getKey();
			String uses = method.inputs().entrySet().stream().map(input -> Text.number(input.getValue()) + " " + name(input.getKey())).collect(Collectors.joining(", "));
			String each = Text.each(way.getValue());
			return method.how() + (uses.isEmpty() ? "" : ", uses " + uses + (method.count() > 1 ? " for " + Text.number(method.count()) : "")) + (each.isEmpty() ? "" : " (" + each + ")");
		}).toList();
		return name + ", quickest first:" + list(ways, MOST_WAYS);
	}

	@Override
	public String traders(String item) {
		Tracker tracker = tracker();
		Collection<Trader> all = tracker.traders().all();
		Set<String> names = new LinkedHashSet<>();
		all.forEach(trader -> trader.offers.forEach(offer -> Stream.of(offer.gives(), offer.cost(), offer.extra()).forEach(stack -> names.addAll(names(stack)))));
		Set<String> fit = Names.find(item, names);
		if (fit.isEmpty()) return "No villager you opened trades " + item + ".";
		Predicate<ItemStack> wanted = stack -> names(stack).stream().anyMatch(fit::contains);
		// Everyone takes or gives emeralds, so those only count alone.
		Predicate<Offer> trade = offer -> wanted.test(offer.gives()) || wanted.test(offer.cost()) || wanted.test(offer.extra());
		List<String> lines = new ArrayList<>();
		all.stream().sorted(Comparator.comparingDouble(trader -> trader.pos.distSqr(client.player.blockPosition()))).forEach(trader -> trader.offers.stream().filter(trade).findFirst().ifPresent(offer -> lines.add(trader.displayName() + " at " + trader.pos.toShortString() + ": "
				+ text(offer.cost()) + (offer.extra().isEmpty() ? "" : " and " + text(offer.extra())) + " for " + text(offer.gives()) + (trader.soldOut(offer) ? ", sold out" : ""))));
		tracker.highlights().show(item, stack -> false, trade);
		return "These trade it:" + list(lines, MOST_TRADERS);
	}

	private static String text(ItemStack stack) {
		return stack.getCount() + " " + stack.getHoverName().getString();
	}

	/** What players may call it: its own name, the item and what is in it. */
	private Set<String> names(ItemStack stack) {
		Set<String> names = new LinkedHashSet<>();
		if (stack.isEmpty()) return names;
		names.add(stack.getHoverName().getString());
		names.add(stack.getItemName().getString());
		if (Things.of(stack) instanceof Thing.Plain(String key)) names.add(name(key));
		return names;
	}

	/** Every stack in these, also inside boxes. */
	private static void all(Stream<ItemStack> stacks, Consumer<ItemStack> each) {
		stacks.filter(stack -> !stack.isEmpty()).forEach(stack -> {
			each.accept(stack);
			all(Things.inside(stack), each);
		});
	}

	private Stream<ItemStack> carried() {
		Inventory bag = client.player.getInventory();
		return IntStream.range(0, bag.getContainerSize()).mapToObj(bag::getItem);
	}

	private Predicate<ItemStack> fitting(String item) {
		Tracker tracker = KitTracker.tracker();
		Set<String> names = new LinkedHashSet<>();
		all(Stream.concat(carried(), tracker.storage().places().stream().flatMap(place -> place.items().stream())), stack -> names.addAll(names(stack)));
		Set<String> fit = Names.find(item, names);
		return fit.isEmpty() ? null : stack -> names(stack).stream().anyMatch(fit::contains);
	}

	@Override
	public Found find(String item) {
		Predicate<ItemStack> wanted = fitting(item);
		if (wanted == null) return null;
		Map<String, Integer> kinds = new LinkedHashMap<>();
		List<Spot> spots = new ArrayList<>();
		count(carried(), wanted, kinds, count -> spots.add(new Spot(count, "in your bag", null)));
		String dimension = client.level.dimension().identifier().toString();
		for (Place place : KitTracker.tracker().storage().places()) {
			count(place.items().stream(), wanted, kinds, count -> {
				boolean here = place.dimension.equals(dimension);
				String where = place.isEnderChest() ? "in your ender chest" : "in " + place.displayName() + " at " + place.pos.toShortString() + (here ? ", " + distance(place.pos) : ", in another dimension");
				spots.add(new Spot(count, where, here ? place.pos : null));
			});
		}
		spots.sort(Comparator.comparingInt(spot -> -spot.count()));
		String what = kinds.entrySet().stream().sorted(Map.Entry.comparingByValue(Comparator.reverseOrder())).limit(4).map(kind -> Text.number(kind.getValue()) + " " + kind.getKey()).collect(Collectors.joining(", ")) + (kinds.size() > 4 ? " and more" : "");
		return new Found(what, kinds.values().stream().mapToInt(Integer::intValue).sum(), spots);
	}

	private void count(Stream<ItemStack> stacks, Predicate<ItemStack> wanted, Map<String, Integer> kinds, Consumer<Integer> result) {
		int[] count = {0};
		all(stacks, stack -> {
			if (!wanted.test(stack)) return;
			count[0] += stack.getCount();
			kinds.merge(stack.is(Items.ENCHANTED_BOOK) ? name(Things.of(stack)) : stack.getHoverName().getString(), stack.getCount(), Integer::sum);
		});
		if (count[0] > 0) result.accept(count[0]);
	}

	private String distance(BlockPos pos) {
		long blocks = Math.round(Math.sqrt(pos.distToCenterSqr(client.player.position())));
		return blocks + (blocks == 1 ? " block away" : " blocks away");
	}

	@Override
	public void show(String item) {
		Predicate<ItemStack> wanted = fitting(item);
		KitTracker.tracker().highlights().show(item, wanted == null ? stack -> false : wanted, offer -> false);
	}

	@Override
	public String storage(int most) {
		Map<String, Integer> kinds = new HashMap<>();
		int[] places = {0};
		for (Place place : KitTracker.tracker().storage().places()) {
			places[0]++;
			all(place.items().stream(), stack -> kinds.merge(Things.of(stack) instanceof Thing.Plain(String key) ? name(key) : stack.getHoverName().getString(), stack.getCount(), Integer::sum));
		}
		if (kinds.isEmpty()) return "Nothing is remembered yet. Open your chests once.";
		List<String> lines = kinds.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey())).map(kind -> Text.number(kind.getValue()) + " " + kind.getKey()).toList();
		return "In " + Text.count(places[0], "container") + ":" + list(lines, most);
	}
}
