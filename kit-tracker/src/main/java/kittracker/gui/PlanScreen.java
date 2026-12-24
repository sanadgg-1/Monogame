package kittracker.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import kittracker.Highlights;
import kittracker.Settings;
import kittracker.Things;
import kittracker.plan.GearPlanner.Job;
import kittracker.plan.Keys;
import kittracker.plan.KitPlan;
import kittracker.plan.Method;
import kittracker.plan.Planner.Step;
import kittracker.plan.Thing;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** What to do next, in order. */
public final class PlanScreen extends TrackerScreen {
	private static final int ROW_HEIGHT = 24;
	private static final int WHERE_LINES = 5;

	public PlanScreen() {
		super("Plan");
	}

	@Override
	protected void init() {
		super.init();
		listTop = 44;
		Settings settings = tracker.settings();
		footer(button(0, 0, 0, "Prices: " + (settings.realTrades ? "your villagers" : settings.cured ? "cured" : "not cured"), "Usual prices with or without curing, or only what the villagers you have opened really sell and what they charge", () -> {
			// Cured, not cured, your villagers, and round again.
			boolean last = settings.realTrades;
			settings.realTrades = !last && !settings.cured;
			settings.cured = last;
			tracker.changed();
			rebuildWidgets();
		}), button(0, 0, 0, "Show while playing: " + (settings.pinned ? "on" : "off"), "Keeps your progress and next steps in the corner of the screen", () -> {
			settings.pinned = !settings.pinned;
			tracker.changed();
			rebuildWidgets();
		}));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		KitPlan plan = tracker.plan();
		if (tracker.kit().lines.isEmpty()) {
			message(graphics, "Set up your kit first, in the Kit tab.");
			return;
		}
		String kits = tracker.kit().wanted == 1 ? "1 kit" : tracker.kit().wanted + " kits";
		if (plan.steps().isEmpty() && plan.jobs().isEmpty()) {
			message(graphics, "You have everything for " + kits + ". Go pack them!");
			return;
		}
		graphics.text(font, shorten(tracker.kit().name + ": " + kits, panelWidth / 2), left, 30, WHITE);
		rightText(graphics, "roughly " + Text.time(plan.seconds()) + " of work", left + panelWidth, 30, GREY);

		List<Object> rows = new ArrayList<>(plan.steps());
		rows.addAll(plan.jobs());
		list(graphics, rows.size(), ROW_HEIGHT, mouseX, mouseY, (g, index, y, hovered) -> {
			if (rows.get(index) instanceof Step step) stepRow(g, step, y, hovered);
			else jobRow(g, (Job) rows.get(index), y, hovered);
		});
	}

	private String name(String key) {
		return Things.name(key, tracker.registries());
	}

	private void stepRow(GuiGraphicsExtractor graphics, Step step, int y, boolean hovered) {
		Method method = step.method();
		graphics.item(Things.icon(step.output(), tracker.registries()), left + 3, y + 3);
		String status = method.inputs().isEmpty() ? "" : status(step.ready(), step.times());
		int room = panelWidth - 40 - font.width(status);
		text(graphics, Text.number(step.missing()) + " " + name(step.output()), left + 24, y + 3, room, WHITE);
		text(graphics, describe(step), left + 24, y + 13, panelWidth - 36, GREY);
		rightText(graphics, status, left + panelWidth - 10, y + 3, step.ready() >= step.times() ? GREEN : step.ready() > 0 ? YELLOW : GREY);
		if (hovered) tooltip(details(step));
		zone(left, y, panelWidth - 6, ROW_HEIGHT, click -> {
			if (isRightClick(click)) lightUp(step);
			else minecraft.gui.setScreen(new MethodScreen(step.output()));
		});
	}

	/** Shows who trades it, or where the ingredients are, or where the ones you have are. */
	private void lightUp(Step step) {
		Method method = step.method();
		String what = name(step.output());
		if (method.kind() == Method.Kind.BUY || method.kind() == Method.Kind.SELL) lightUp(what, stack -> false, offer -> tracker.wants(step, offer));
		else if (method.inputs().isEmpty()) lightUp(what, Highlights.any(Stream.of(step.output()), tracker), offer -> false);
		else lightUp("Items for " + what, Highlights.any(method.inputs().keySet().stream(), tracker), offer -> false);
	}

	private void lightUp(Job job) {
		lightUp("Items for " + name(job.want().item()), Highlights.any(job.needs().keySet().stream(), tracker)
				.or(stack -> job.owned() && Things.of(stack).equals(job.start())), offer -> false);
	}

	/** One line on how to do a step, with everything it uses. */
	private String describe(Step step) {
		Method method = step.method();
		if (method.inputs().isEmpty()) return method.how();
		String uses = method.inputs().entrySet().stream().map(input -> Text.number(input.getValue() * step.times()) + " " + name(input.getKey())).collect(Collectors.joining(", "));
		return method.how() + (method.kind() == Method.Kind.SELL ? ": " : " with ") + uses;
	}

	private static String status(double ready, double times) {
		if (ready >= times) return "Ready";
		return ready > 0 ? "Ready for " + Text.number(ready) + " of " + Text.number(times) : "Needs items first";
	}

	private List<Component> details(Step step) {
		Method method = step.method();
		List<Component> text = new ArrayList<>();
		text.add(Component.literal(name(step.output())));
		text.add(Text.grey("The plan uses " + Text.number(step.need()) + ", you have " + Text.number(step.have())));
		if (!method.inputs().isEmpty()) {
			text.add(Component.empty());
			text.add(Component.literal(method.how() + (step.times() > 1 ? ", " + Text.number(step.times()) + " times" : "")));
			method.inputs().forEach((input, amount) -> text.add(amount(input, amount * step.times())));
		}
		if (method.perRestock() > 0) {
			double villagers = Math.ceil(step.times() / method.perRestock());
			text.add(Text.grey("One villager does this " + method.perRestock() + " times per restock"));
			if (villagers > 1) text.add(Text.grey("so visit " + Text.number(villagers) + " villagers, or come back after restocks"));
		}
		if (step.output().equals(Keys.XP)) text.add(Text.grey("Every trade gives 3 to 6 XP, so selling often covers this"));
		List<String> where = tracker.whereIs(new Thing.Plain(step.output()));
		where.stream().limit(WHERE_LINES).forEach(found -> text.add(Text.grey(found)));
		text.add(Text.grey("Takes " + (step.seconds() < 30 ? "" : "roughly ") + Text.time(step.seconds())));
		if (step.method().kind() == Method.Kind.BUY || step.method().kind() == Method.Kind.SELL) {
			long sellers = tracker.traders().all().stream().filter(trader -> trader.offers.stream().anyMatch(offer -> tracker.wants(step, offer) && !trader.soldOut(offer))).count();
			text.add(Text.grey(sellers == 0 ? "No villager you opened does this" : Text.count((int) sellers, "villager") + " you know can do this now"));
			text.add(Text.colored("Right-click to light them up", ChatFormatting.YELLOW));
		} else {
			text.add(Text.colored("Right-click to light up the chests for it", ChatFormatting.YELLOW));
		}
		int ways = tracker.methods().of(step.output()).size();
		if (ways > 1) text.add(Text.colored("Click for " + (ways - 1) + (ways == 2 ? " other way" : " other ways"), ChatFormatting.YELLOW));
		return text;
	}

	/** "12 of 40 Stick", green once there is enough. */
	private Component amount(String key, double needed) {
		double have = (Keys.isChoice(key) ? tracker.methods().members(key) : List.of(key)).stream()
				.mapToDouble(item -> tracker.stock().plain().getOrDefault(item, 0.0)).sum();
		return Text.colored(Text.number(Math.min(have, needed)) + " of " + Text.number(needed) + " " + name(key), have >= needed - 1e-6 ? ChatFormatting.GREEN : ChatFormatting.GRAY);
	}

	private void jobRow(GuiGraphicsExtractor graphics, Job job, int y, boolean hovered) {
		int ready = KitPlan.ready(job, tracker.stock().plain());
		String status = job.books() == null ? "Too expensive" : status(ready, job.count());
		graphics.item(Things.icon(job.want(), tracker.registries()), left + 3, y + 3);
		text(graphics, "Finish " + job.count() + " " + name(job.want().item()), left + 24, y + 3, panelWidth - 40 - font.width(status), WHITE);
		text(graphics, describe(job), left + 24, y + 13, panelWidth - 36, GREY);
		rightText(graphics, status, left + panelWidth - 10, y + 3, job.books() == null ? RED : ready >= job.count() ? GREEN : ready > 0 ? YELLOW : GREY);
		if (hovered) tooltip(details(job));
		zone(left, y, panelWidth - 6, ROW_HEIGHT, click -> {
			if (isRightClick(click)) lightUp(job);
		});
	}

	private static String describe(Job job) {
		List<String> parts = new ArrayList<>();
		if (job.wipe()) parts.add("grindstone");
		if (job.books() != null && !job.books().steps().isEmpty()) parts.add("anvil with " + job.needs().keySet().stream().filter(key -> key.startsWith("minecraft:enchanted_book")).count() + " books");
		if (job.upgrade()) parts.add("netherite upgrade");
		String text = String.join(", then ", parts);
		return text.isEmpty() ? "" : Character.toUpperCase(text.charAt(0)) + text.substring(1);
	}

	private List<Component> details(Job job) {
		List<Component> text = new ArrayList<>();
		text.add(Component.literal(name(job.want().item())));
		if (job.owned()) {
			text.add(Text.grey("Starts from one you already have:"));
			tracker.whereIs(job.start()).stream().limit(WHERE_LINES).forEach(found -> text.add(Text.grey(found)));
		}
		if (job.wipe() || !job.owned()) text.add(Component.literal("Use a grindstone first if it has any enchantments"));
		if (job.books() == null) {
			text.add(Text.colored("No anvil order stays under 40 levels. Remove an enchantment.", ChatFormatting.RED));
		} else if (!job.books().steps().isEmpty()) {
			text.add(Component.literal("Anvil, in this order (books in brackets go together first):"));
			for (int i = 0; i < job.books().steps().size(); i++) {
				String step = job.books().steps().get(i).toString();
				text.add(Text.grey((i + 1) + ". " + Things.readableBooks(step, tracker.registries())));
			}
			text.add(Text.grey(Text.number(job.books().xp()) + " XP each, highest step " + job.books().highestStep() + " levels"));
		}
		if (job.upgrade()) text.add(Component.literal("Last: smithing table with a netherite ingot and an upgrade template"));
		text.add(Component.empty());
		text.add(Component.literal("Needs for " + (job.count() == 1 ? "it:" : "all " + job.count() + ":")));
		for (Map.Entry<String, Double> need : job.needs().entrySet()) text.add(amount(need.getKey(), need.getValue() * job.count()));
		text.add(Text.colored("Right-click to light up the chests for it", ChatFormatting.YELLOW));
		return text;
	}
}
