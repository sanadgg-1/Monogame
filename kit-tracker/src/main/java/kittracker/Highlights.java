package kittracker;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import kittracker.plan.Keys;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Makes the chests and villagers the player is looking for glow through walls, and the items inside them too. */
public final class Highlights {
	private static final int LIFETIME = 60 * 20;
	private static final int MAX_SHOWN = 12;
	private static final int COLOR = 0x55FFFF;
	private static final int EDGE = 14;

	/** Either a container or a villager. */
	private record Target(Place place, Trader trader) {
		BlockPos pos() {
			return place != null ? place.pos : trader.pos;
		}

		String dimension() {
			return place != null ? place.dimension : trader.dimension;
		}

		String name() {
			return place != null ? place.displayName() : trader.displayName();
		}
	}

	private final Minecraft client = Minecraft.getInstance();
	private final Tracker tracker;
	private List<Target> targets = List.of();
	private Predicate<ItemStack> items = stack -> false;
	private int ticksLeft;

	Highlights(Tracker tracker) {
		this.tracker = tracker;
	}

	/**
	 * Lights up the nearest containers with matching items and villagers with matching trades.
	 *
	 * @param what a name for what is being looked for
	 */
	public void show(String what, Predicate<ItemStack> items, Predicate<Offer> trades) {
		List<Target> found = new ArrayList<>();
		tracker.storage().places().stream().filter(place -> place.items().stream().anyMatch(stack -> contains(stack, items))).forEach(place -> found.add(new Target(place, null)));
		tracker.traders().all().stream().filter(trader -> trader.offers.stream().anyMatch(trades)).forEach(trader -> found.add(new Target(null, trader)));
		show(what, found, items);
	}

	public void show(Place place) {
		show(place.displayName(), List.of(new Target(place, null)), stack -> false);
	}

	public void show(Trader trader) {
		show(trader.displayName(), List.of(new Target(null, trader)), stack -> false);
	}

	/** Lights up these villagers without a message, instead of what was lit up before. */
	public void mark(Collection<Trader> traders) {
		targets = traders.stream().map(trader -> new Target(null, trader)).sorted(Comparator.comparingDouble(this::distance)).limit(MAX_SHOWN).toList();
		items = stack -> false;
		ticksLeft = LIFETIME;
	}

	private void show(String what, List<Target> found, Predicate<ItemStack> filter) {
		String dimension = client.level.dimension().identifier().toString();
		List<Target> here = found.stream().filter(target -> target.dimension().equals(dimension)).sorted(Comparator.comparingDouble(this::distance)).toList();
		targets = here.stream().limit(MAX_SHOWN).toList();
		items = filter;
		ticksLeft = LIFETIME;
		boolean ender = found.stream().anyMatch(target -> target.place() != null && target.place().isEnderChest());
		long elsewhere = found.size() - here.size() - (ender ? 1 : 0);
		String message;
		if (!here.isEmpty()) message = what + ": " + (here.size() == 1 ? "1 place" : here.size() + " places") + ", nearest " + Math.round(distance(here.getFirst())) + " blocks away";
		else if (ender) message = what + ": in your ender chest";
		else if (elsewhere > 0) message = what + ": only in another dimension";
		else message = what + ": not in any chest you opened";
		client.player.sendOverlayMessage(Component.literal(message));
	}

	private double distance(Target target) {
		return Math.sqrt(target.pos().distToCenterSqr(client.player.position()));
	}

	/** Whether this is a wanted item, or a box with one inside. */
	private static boolean contains(ItemStack stack, Predicate<ItemStack> items) {
		return items.test(stack) || Things.inside(stack).anyMatch(inside -> contains(inside, items));
	}

	public boolean isEmpty() {
		return targets.isEmpty();
	}

	void clear() {
		targets = List.of();
		items = stack -> false;
	}

	void tick() {
		if (ticksLeft > 0 && --ticksLeft == 0) clear();
	}

	/** A container was opened, so it no longer has to be found. */
	void found(Place place) {
		targets = targets.stream().filter(target -> target.place() == null || !target.place().id().equals(place.id())).toList();
	}

	void found(Entity trader) {
		targets = targets.stream().filter(target -> target.trader() == null || !target.trader().id.equals(trader.getUUID())).toList();
	}

	/** Fades in and out twice a second. */
	private static float pulse() {
		return 0.5F + 0.5F * (float) Math.sin(System.currentTimeMillis() % 1000 / 1000.0 * 2 * Math.PI);
	}

	// Boxes in the world

	void drawInWorld(LevelExtractionContext context) {
		if (targets.isEmpty()) return;
		float pulse = pulse();
		GizmoStyle style = GizmoStyle.strokeAndFill(0xFF000000 | COLOR, 2.5F, (int) (40 + 60 * pulse) << 24 | COLOR);
		for (Target target : targets) Gizmos.cuboid(box(target, context.deltaTracker()).inflate(0.03), style).setAlwaysOnTop();
	}

	private AABB box(Target target, DeltaTracker delta) {
		if (target.trader() != null) {
			Entity villager = entity(target.trader().id);
			if (villager == null) return AABB.unitCubeFromLowerCorner(Vec3.atLowerCornerOf(target.pos())).expandTowards(0, 1, 0);
			Vec3 pos = villager.getPosition(delta.getGameTimeDeltaPartialTick(true));
			return villager.getDimensions(villager.getPose()).makeBoundingBox(pos);
		}
		AABB box = new AABB(target.pos());
		BlockState state = client.level.getBlockState(target.pos());
		if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			box = box.minmax(new AABB(ChestBlock.getConnectedBlockPos(target.pos(), state)));
		}
		return box;
	}

	private Entity entity(UUID id) {
		return client.level.getEntity(id);
	}

	// Names and distances on the screen, at the edge for what is out of view

	void drawOnScreen(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		if (targets.isEmpty() || client.player == null || client.level == null) return;
		for (Target target : targets.reversed()) {
			AABB box = box(target, delta);
			Vec3 point = new Vec3(box.getCenter().x, box.maxY + (target.trader() == null ? 0.35 : 1.2), box.getCenter().z);
			String text = target.name() + " " + Math.round(distance(target)) + "m";
			int half = client.font.width(text) / 2 + 3;
			Vec3 at = clampToScreen(ScreenPoint.of(client, point), point, graphics, half);
			int x = (int) at.x;
			int y = (int) at.y;
			graphics.fill(x - half, y - 5, x + half, y + 6, 0x90000000);
			graphics.fill(x - half, y + 5, x + half, y + 6, 0xFF000000 | COLOR);
			graphics.centeredText(client.font, text, x, y - 4, 0xFFFFFFFF);
		}
	}

	private Vec3 clampToScreen(ScreenPoint projected, Vec3 point, GuiGraphicsExtractor graphics, int half) {
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		double x = projected.x();
		double y = projected.y();
		if (!projected.inFront()) {
			// Behind the player: put it on the side to turn to.
			Camera camera = client.gameRenderer.mainCamera();
			x = camera.leftVector().dot(point.subtract(camera.position()).toVector3f()) > 0 ? 0 : width;
			y = height / 2.0;
		}
		return new Vec3(Math.clamp(x, half + 2, Math.max(half + 2, width - half - 2)), Math.clamp(y, EDGE, height - 50.0), 0);
	}

	// Items in an open container

	void drawInContainer(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
		if (ticksLeft == 0) return;
		int color = (int) (120 + 135 * pulse()) << 24 | COLOR;
		for (Slot slot : screen.getMenu().slots) {
			if (!slot.isActive() || slot.container == client.player.getInventory() || !slot.hasItem() || !contains(slot.getItem(), items)) continue;
			graphics.outline(screen.leftPos + slot.x - 1, screen.topPos + slot.y - 1, 18, 18, color);
		}
	}

	/** Whether a stack has any of these planner keys. */
	public static Predicate<ItemStack> any(Stream<String> keys, Tracker tracker) {
		List<String> wanted = keys.flatMap(key -> Keys.isChoice(key) ? tracker.methods().members(key).stream() : Stream.of(key)).toList();
		return stack -> wanted.contains(Offer.key(stack));
	}
}
