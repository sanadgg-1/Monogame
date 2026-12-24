package kittracker.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import kittracker.Settings;
import kittracker.Things;
import kittracker.plan.Method;
import kittracker.plan.Planner.Step;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Picks how to get one item. */
final class MethodScreen extends TrackerScreen {
	private static final int ROW_HEIGHT = 24;

	private final String item;
	/** Every way, quickest first, with seconds per item. */
	private final Map<Method, Double> ways;

	MethodScreen(String item) {
		super("Ways to get it");
		this.item = item;
		ways = tracker.waysToGet(item);
	}

	@Override
	protected void init() {
		super.init();
		listTop = 54;
		footer(button(0, 0, 0, "Back", null, () -> minecraft.gui.setScreen(new PlanScreen())));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.item(Things.icon(item, tracker.registries()), left, 30);
		graphics.text(font, "How do you want to get " + Things.name(item, tracker.registries()) + "?", left + 22, 35, WHITE);

		Settings settings = tracker.settings();
		String picked = settings.methods.get(item);
		Method used = tracker.plan().steps().stream().filter(step -> step.output().equals(item)).map(Step::method).findFirst().orElse(null);
		List<Method> options = new ArrayList<>();
		options.add(null);
		options.addAll(ways.keySet());
		list(graphics, options.size(), ROW_HEIGHT, mouseX, mouseY, (g, index, y, hovered) -> {
			Method option = options.get(index);
			boolean selected = option == null ? picked == null : option.id().equals(picked);
			if (selected) g.outline(left, y, panelWidth - 6, ROW_HEIGHT - 1, GREEN);
			if (option == null) {
				g.text(font, "Let the plan decide", left + 6, y + 3, WHITE);
				if (used != null) text(g, picked == null ? "Now: " + used.how() : "Goes back to the usual way", left + 6, y + 13, panelWidth - 20, GREY);
			} else {
				String time = Text.each(ways.get(option));
				text(g, option.how(), left + 6, y + 3, panelWidth - 30 - font.width(time), WHITE);
				rightText(g, time, left + panelWidth - 10, y + 3, GREY);
				text(g, uses(option), left + 6, y + 13, panelWidth - 20, GREY);
			}
			zone(left, y, panelWidth - 6, ROW_HEIGHT, click -> {
				if (option == null) settings.methods.remove(item);
				else settings.methods.put(item, option.id());
				tracker.changed();
				minecraft.gui.setScreen(new PlanScreen());
			});
		});
	}

	private String uses(Method method) {
		String makes = method.count() == 1 ? "" : ", makes " + Text.number(method.count());
		if (method.inputs().isEmpty()) return "No materials needed";
		// Prices are averages, so they can have a fraction.
		return "Uses " + method.inputs().entrySet().stream()
				.map(input -> (input.getValue() < 1 ? "a little" : trim(input.getValue())) + " " + Things.name(input.getKey(), tracker.registries()))
				.collect(Collectors.joining(", ")) + makes;
	}

	private static String trim(double value) {
		return value == Math.rint(value) ? Text.number(value) : String.format(java.util.Locale.ROOT, "about %.1f", value);
	}
}
