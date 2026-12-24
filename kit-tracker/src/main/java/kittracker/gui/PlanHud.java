package kittracker.gui;

import java.util.ArrayList;
import java.util.List;
import kittracker.KitTracker;
import kittracker.Things;
import kittracker.Tracker;
import kittracker.plan.GearPlanner.Job;
import kittracker.plan.KitPlan;
import kittracker.plan.Planner.Step;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.world.item.ItemStack;

/** Progress and the next few steps, in the corner of the screen. */
public final class PlanHud {
	private static final int MAX_STEPS = 4;
	private static final int REFRESH_TICKS = 20;
	/** Where other mods find how much of the corner is taken. Sanadian HUD puts its own panels below. */
	private static final String SHARED_HEIGHT = "kittracker:hud_height";

	private record Line(ItemStack icon, String text) {}

	private final Tracker tracker = KitTracker.tracker();
	private String title = "";
	private List<Line> lines = List.of();
	private int ticks;

	public void tick(Minecraft client) {
		if (client.player == null || tracker.storage() == null || !tracker.settings().pinned || ++ticks % REFRESH_TICKS != 0) return;
		tracker.refresh();
		KitPlan plan = tracker.plan();
		title = tracker.kit().name + ": " + plan.complete() + " of " + tracker.kit().wanted + " ready";
		List<Line> next = new ArrayList<>();
		for (Step step : plan.steps()) {
			if (step.method().inputs().isEmpty() || step.ready() > 0) {
				next.add(new Line(Things.icon(step.output(), tracker.registries()), Text.number(step.missing()) + " " + Things.name(step.output(), tracker.registries())));
			}
		}
		for (Job job : plan.jobs()) {
			int ready = KitPlan.ready(job, tracker.stock().plain());
			if (ready > 0) next.add(new Line(Things.icon(job.want(), tracker.registries()), "Finish " + ready + " " + Things.name(job.want().item(), tracker.registries())));
		}
		lines = next.stream().limit(MAX_STEPS).toList();
	}

	public void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft client = Minecraft.getInstance();
		DebugScreenOverlay debug = client.gui.hud.getDebugOverlay();
		boolean shown = tracker.storage() != null && tracker.settings().pinned && !title.isEmpty() && !debug.showDebugScreen()
				&& !(client.gui.screen() instanceof TrackerScreen);
		int height = 14 + lines.size() * 17;
		FabricLoader.getInstance().getObjectShare().put(SHARED_HEIGHT, shown ? 2 + height : 0);
		if (!shown) return;
		int width = client.font.width(title);
		for (Line line : lines) width = Math.max(width, 18 + client.font.width(line.text()));
		graphics.fill(2, 2, width + 10, 2 + height, 0x80000000);
		graphics.text(client.font, title, 6, 5, TrackerScreen.WHITE);
		int y = 15;
		for (Line line : lines) {
			graphics.item(line.icon(), 5, y);
			graphics.text(client.font, line.text(), 24, y + 4, TrackerScreen.GREY);
			y += 17;
		}
	}
}
