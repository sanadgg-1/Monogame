package kittracker.gui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import kittracker.KitTracker;
import kittracker.Offer;
import kittracker.ScreenPoint;
import kittracker.Tracker;
import kittracker.Trader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Shows the best trade above the heads of villagers the player knows, and every trade of the one pointed at. */
public final class VillagerLabels {
	private static final int RANGE = 20;
	private static final int UPDATE_TICKS = 5;
	private static final int PLAN_TICKS = 20;
	private static final float SMALL = 0.5F;
	private static final int BACKGROUND = 0xB8101010;
	private static final int WANTED = 0xFF55FF55;

	private record Row(Offer offer, boolean wanted, boolean soldOut) {}

	private record Label(Villager villager, Trader trader, List<Row> rows) {}

	private final Tracker tracker = KitTracker.tracker();
	private List<Label> labels = List.of();
	private Label looked;
	private int ticks;

	public void tick(Minecraft client) {
		if (client.player == null || tracker.traders() == null || !tracker.settings().labels || client.gui.screen() instanceof TrackerScreen) {
			labels = List.of();
			looked = null;
			return;
		}
		if (++ticks % UPDATE_TICKS != 0) return;
		if (!labels.isEmpty() && ticks % PLAN_TICKS == 0) tracker.refresh();
		List<Label> now = new ArrayList<>();
		for (Entity entity : client.level.entitiesForRendering()) {
			if (!(entity instanceof Villager villager) || !villager.closerThan(client.player, RANGE)) continue;
			Trader trader = tracker.traders().get(villager.getUUID());
			if (trader != null && client.player.hasLineOfSight(villager)) now.add(new Label(villager, trader, rows(trader)));
		}
		now.sort(Comparator.comparingDouble(label -> -label.villager().distanceToSqr(client.player)));
		labels = now;
		Vec3 eyes = client.player.getEyePosition();
		Vec3 view = eyes.add(client.player.getViewVector(1).scale(RANGE));
		// Nearest last, as sorted above.
		looked = now.reversed().stream().filter(label -> label.villager().getBoundingBox().inflate(0.1).clip(eyes, view).isPresent()).findFirst().orElse(null);
	}

	/** Best first: what the plan wants, then books, then what takes the longest to unlock. */
	private List<Row> rows(Trader trader) {
		List<Row> rows = new ArrayList<>();
		for (Offer offer : trader.offers) rows.add(new Row(offer, tracker.timesWanted(offer) > 0, trader.soldOut(offer)));
		List<Row> best = new ArrayList<>(rows.reversed());
		best.sort(Comparator.comparing((Row row) -> !row.wanted()).thenComparing(Row::soldOut).thenComparing(row -> !row.offer().gives().is(Items.ENCHANTED_BOOK)));
		return best;
	}

	public void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || labels.isEmpty() || client.gui.screen() instanceof TrackerScreen) return;
		for (Label label : labels) {
			if (label == looked || label.villager().isRemoved()) continue;
			Vec3 head = label.villager().getPosition(delta.getGameTimeDeltaPartialTick(true)).add(0, label.villager().getBbHeight() + (label.villager().hasCustomName() ? 0.8 : 0.35), 0);
			ScreenPoint at = ScreenPoint.of(client, head);
			if (!at.inFront()) continue;
			// About as wide as one villager, so a packed trading hall stays readable.
			float scale = (float) Math.clamp(5 / head.distanceTo(client.player.getEyePosition()), 0.35, 1.2);
			graphics.pose().pushMatrix();
			graphics.pose().translate((float) at.x(), (float) at.y());
			graphics.pose().scale(scale, scale);
			drawAboveHead(client, graphics, label);
			graphics.pose().popMatrix();
		}
		if (looked != null && client.gui.screen() == null) drawAll(client, graphics, looked);
	}

	/** One icon with a small name and price under it. */
	private static void drawAboveHead(Minecraft client, GuiGraphicsExtractor graphics, Label label) {
		List<Row> rows = label.rows();
		Row row = rows.getFirst();
		Offer offer = row.offer();
		boolean buying = !offer.paysEmeralds();
		List<String> lines = new ArrayList<>();
		if (offer.gives().is(Items.ENCHANTED_BOOK)) lines.add(TradeRow.name(offer.gives()));
		lines.add(row.soldOut() ? "back in " + Text.clock(label.trader().restocksIn()) : buying ? offer.cost().getCount() + " " + offer.cost().getHoverName().getString().toLowerCase(Locale.ROOT) : "wants " + offer.cost().getCount());
		long more = rows.stream().filter(other -> other != row && other.wanted() && !other.soldOut()).count();
		if (more > 0) lines.add("+" + more + " more");

		int width = 18;
		for (String line : lines) width = Math.max(width, (int) (client.font.width(line) * SMALL) + 4);
		int height = 18 + lines.size() * 6;
		background(graphics, -width / 2, -height, width, height, row.wanted() && !row.soldOut());
		graphics.item(buying ? offer.gives() : offer.cost(), -8, -height + 1);
		graphics.pose().translate(0, -height + 18);
		graphics.pose().scale(SMALL, SMALL);
		int y = 0;
		for (String line : lines) {
			graphics.centeredText(client.font, line, 0, y, row.soldOut() ? TrackerScreen.RED : row.wanted() ? WANTED : TrackerScreen.WHITE);
			y += 11;
		}
	}

	/** Every trade in the order the villager lists them, next to the crosshair. */
	private void drawAll(Minecraft client, GuiGraphicsExtractor graphics, Label label) {
		Trader trader = label.trader();
		List<Row> rows = trader.offers.stream().map(offer -> label.rows().stream().filter(row -> row.offer() == offer).findFirst().orElseThrow()).toList();
		String hint = label.villager().getVillagerData().level() > trader.level ? "Open it to see its new trades"
				: rows.stream().anyMatch(Row::soldOut) ? "Restocks in about " + Text.clock(trader.restocksIn()) : "";
		int width = Math.max(client.font.width(trader.displayName()), client.font.width(hint));
		for (Row row : rows) width = Math.max(width, TradeRow.width(row.offer(), true));
		int height = 14 + rows.size() * TradeRow.HEIGHT + (hint.isEmpty() ? 0 : 11);
		int x = Math.min(graphics.guiWidth() / 2 + 14, graphics.guiWidth() - width - 10);
		int y = Math.max(2, graphics.guiHeight() / 2 - height / 2);
		background(graphics, x, y, width + 8, height, false);
		graphics.text(client.font, trader.displayName(), x + 4, y + 4, TrackerScreen.YELLOW);
		y += 14;
		for (Row row : rows) {
			if (row.wanted() && !row.soldOut()) graphics.fill(x, y, x + 2, y + TradeRow.HEIGHT - 1, WANTED);
			TradeRow.draw(graphics, row.offer(), x + 4, y, true, row.soldOut(), row.wanted() ? WANTED : TrackerScreen.WHITE);
			y += TradeRow.HEIGHT;
		}
		if (!hint.isEmpty()) graphics.text(client.font, hint, x + 4, y, TrackerScreen.GREY);
	}

	private static void background(GuiGraphicsExtractor graphics, int x, int y, int width, int height, boolean wanted) {
		graphics.fill(x, y, x + width, y + height, BACKGROUND);
		if (wanted) graphics.fill(x, y, x + 1, y + height, WANTED);
	}
}
