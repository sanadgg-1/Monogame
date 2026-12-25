package grindworker;

import grindworker.PathFinder.Step;
import grindworker.Terrain.Cell;
import grindworker.Terrain.Kind;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Walks the player somewhere without falling, burning or drowning, and finds a new way when something changes. */
public final class Walker {
	public enum State { WALKING, THERE, STUCK }

	private static final int STUCK_TICKS = 40;
	/** So long the player may be where they have already been. */
	private static final int MOST_STILL = 20 * 12;
	/** Baritone gets the first try with every way, and another one if the built-in path finder can't help either. */
	private static final int GUIDE_TRIES = 2;
	/** Once the built-in path finder is past what stopped Baritone by this many blocks, Baritone goes on, but not again and again. */
	private static final int PAST = 6;
	private static final int MOST_GUIDE_TRIES = 5;
	/** So long Baritone may push against something, or think. */
	private static final int GUIDE_STILL = 60;
	private static final int MOST_RETRIES = 5;
	private static final double PASSED = 0.35;
	private static final double ARRIVED = 0.25;
	private static final int LOOK_AHEAD = 4;
	private static final int SPRINT_FROM_FOOD = 7;
	/** A longer way than it can see at once has to bring it this much closer each time. */
	private static final double PROGRESS = 3;

	private final Minecraft client = Minecraft.getInstance();
	private final Config config;
	private final Body body;
	private Goal goal;
	private PathFinder search;
	private List<Step> path;
	private boolean complete;
	private int index;
	private int onStep;
	private int retries;
	private int doorDelay;
	/** A door that the player opened and has not closed yet. */
	private BlockPos opened;
	private double closest;
	/** Blocks the player has been on, on the way to this goal. Walking back and forth is no progress. */
	private final LongOpenHashSet visited = new LongOpenHashSet();
	private int newGround;
	private int still;

	/** Baritone, or null as long as it was not needed or is not there. */
	private BaritoneGuide guide;
	private boolean guided;
	/** How often Baritone had its turn with this goal. */
	private int guideTries;
	/** Whether a job wanted to walk in this tick. */
	private boolean asked;
	/** Doors close by that are closed, to notice the ones that Baritone opens. */
	private final Set<BlockPos> closed = new HashSet<>();
	private boolean inDoor;
	/** Where the player was when it last moved with Baritone, and for how long it has not moved since. */
	private Vec3 stoodAt = Vec3.ZERO;
	private int stood;
	private int guidedTicks;

	Walker(Config config, Body body) {
		this.config = config;
		this.body = body;
	}

	/** Whether Baritone is there for other mods to use. Its standalone version is not. */
	static boolean hasBaritone() {
		return Baritone.IS_THERE;
	}

	private static final class Baritone {
		static final boolean IS_THERE = look();

		private static boolean look() {
			try {
				Class.forName("baritone.api.BaritoneAPI", false, Walker.class.getClassLoader());
				GrindWorker.LOGGER.info("Baritone finds the way");
				return true;
			} catch (ClassNotFoundException | LinkageError e) {
				return false;
			}
		}
	}

	/** Who finds the way, for the menus: "Baritone", "built in", or "wrong Baritone" for the version that other mods can't use. */
	static String finder(Config config) {
		if (!config.baritone) return "built in";
		if (hasBaritone()) return "Baritone";
		return FabricLoader.getInstance().isModLoaded("baritone") ? "wrong Baritone" : "built in";
	}

	/** Forgets the way. */
	public void reset() {
		stopGuide();
		goal = null;
		search = null;
		path = null;
		opened = null;
	}

	/** Call every tick with the same goal until it is no longer walking. */
	public State go(Goal to) {
		asked = true;
		LocalPlayer player = client.player;
		BlockPos feet = Terrain.feet(player.getX(), player.getY(), player.getZ());
		if (to != goal) {
			reset();
			goal = to;
			retries = 0;
			closest = Double.POSITIVE_INFINITY;
			guideTries = 0;
			newWay();
			if (!to.reached(feet)) startGuide();
		}
		if (visited.add(feet.asLong())) {
			newGround++;
			still = 0;
		} else {
			still++;
		}
		if (guided) {
			State state = followGuide(player);
			if (state == State.WALKING) return state;
			if (state == State.STUCK) GrindWorker.LOGGER.info("Baritone got stuck at {} after {} ticks, {} blocks from {}. The built-in path finder has a try", feet.toShortString(), guidedTicks, (int) Math.ceil(goal.left(feet)), guide);
			stopGuide();
			// The last step to the middle of the block, or all of it if Baritone knows no way.
			newWay();
		}
		if (guideTries > 0 && guideTries < MOST_GUIDE_TRIES && newGround > PAST && opened == null && player.onGround() && !to.reached(feet) && startGuide()) {
			path = null;
			search = null;
			newWay();
			return State.WALKING;
		}
		State state = still > MOST_STILL ? stuck() : walk(player);
		if (state == State.THERE) newWay();
		if (state != State.STUCK) return state;
		newWay();
		search = null;
		retries = 0;
		// Two path finders find more than one.
		return guideTries < GUIDE_TRIES && startGuide() ? State.WALKING : State.STUCK;
	}

	private void newWay() {
		visited.clear();
		newGround = still = 0;
	}

	/** Call at the end of every tick. Baritone would walk on while the job does something else. */
	void tick() {
		if (guided && !asked) reset();
		asked = false;
	}

	/** Whether Baritone moves the player right now. */
	boolean isGuided() {
		return guided;
	}

	// Baritone

	private boolean startGuide() {
		if (!config.baritone || goal.careful() || goal.area() == null || !hasBaritone()) return false;
		guideTries++;
		guideTries++;
		stood = guidedTicks = 0;

		opened = null;
		inDoor = false;
		if (guide == null) guide = new BaritoneGuide();
		guided = guide.start(goal.area(), config.sprint);
		return guided;
	}

	private void stopGuide() {
		if (!guided) return;
		guided = false;
		opened = null;
		guide.stop();
	}

	private State followGuide(LocalPlayer player) {
		if (player.position().distanceToSqr(stoodAt) > 0.25) {
			stoodAt = player.position();
			stood = 0;
		}
		guidedTicks++;
		if (still > MOST_STILL || ++stood > GUIDE_STILL) return State.STUCK;
		boolean atDoor = watchDoors(player);
		if (opened != null) {
			boolean inside = player.getBoundingBox().inflate(0.1).intersects(new AABB(opened));
			if (inside) inDoor = true;
			if (inDoor && !inside && !guide.leadsThrough(opened)) {
				guide.stop();
				if (closeDoor(player)) return State.WALKING;
				opened = null;
				inDoor = false;
				return guide.start(goal.area(), config.sprint) ? State.WALKING : State.STUCK;
			}
		}
		if (guide.isWalking()) {
			Vec3 ahead = guide.ahead();
			// It has to look at a door to open it.
			if (atDoor || ahead == null) body.letGo();
			else body.look(ahead);
			return State.WALKING;
		}
		if (!guide.hasArrived()) return State.STUCK;
		if (!guide.isPartly()) return State.THERE;
		return guide.start(goal.area(), config.sprint) ? State.WALKING : State.STUCK;
	}

	/** Remembers the door that Baritone opens, to close it again. @return whether a closed one is near */
	private boolean watchDoors(LocalPlayer player) {
		BlockPos feet = Terrain.feet(player.getX(), player.getY(), player.getZ());
		boolean near = false;
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 1, 3))) {
			BlockState state = player.level().getBlockState(pos);
			if (!Terrain.isDoor(state)) continue;
			if (!state.getValue(BlockStateProperties.OPEN)) {
				closed.add(pos.immutable());
				near = true;
			} else if (closed.remove(pos) && opened == null) {
				opened = pos.immutable();
				inDoor = false;
				onStep = 0;
				doorDelay = 5;
			}
		}
		return near;
	}

	// The own path finder

	private State walk(LocalPlayer player) {
		if (path == null) {
			if (search == null) {
				// Not in the middle of a jump.
				if (!player.onGround() && !player.isInWater() && !player.onClimbable()) return State.WALKING;
				search = new PathFinder(new Terrain(player.level()), start(player), goal);
			}
			if (!search.run()) return State.WALKING;
			path = search.path();
			complete = search.isFound();
			search = null;
			index = path.getFirst().cell().floor() > player.getY() + 0.1 && path.getFirst().cell().kind() == Kind.STAND ? 0 : Math.min(1, path.size() - 1);
			onStep = 0;
			if (!complete) {
				double left = goal.left(path.getLast().pos());
				if (goal.careful() || left > closest - PROGRESS) return stuck();
				closest = left;
			}
		}
		return follow(player);
	}

	private State stuck() {
		path = null;
		return State.STUCK;
	}

	/** The block to start from. Next to a wall or an edge that is not always the one below the player. */
	static BlockPos start(LocalPlayer player) {
		BlockPos feet = Terrain.feet(player.getX(), player.getY(), player.getZ());
		Terrain terrain = new Terrain(player.level());
		if (terrain.at(feet).kind() != Kind.AIR && terrain.at(feet).kind() != Kind.WALL) return feet;
		// On the low half of stairs, or on the edge of something else that is higher in its middle.
		Cell above = terrain.at(feet.above());
		if (above.kind() == Kind.STAND && above.floor() > player.getY() && above.floor() - player.getY() <= Terrain.STEP) return feet.above();
		BlockPos best = feet;
		double nearest = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, 0, -1), feet.offset(1, 0, 1))) {
			Kind kind = terrain.at(pos).kind();
			double away = pos.distToCenterSqr(player.getX(), pos.getY() + 0.5, player.getZ());
			if (kind != Kind.STAND || away >= nearest || Math.abs(terrain.at(pos).floor() - player.getY()) > 0.1) continue;
			nearest = away;
			best = pos.immutable();
		}
		return best;
	}

	private State follow(LocalPlayer player) {
		if (opened != null && closeDoor(player)) return State.WALKING;
		while (index < path.size() - 1 && (isAt(player, index, PASSED) || isAt(player, index + 1, 0.7) && away(player, index + 1) < away(player, index))) {
			index++;
			onStep = 0;
		}
		boolean last = index == path.size() - 1;
		if (last && isAt(player, index, ARRIVED)) {
			if (!complete) {
				path = null;
				return State.WALKING;
			}
			return player.getDeltaMovement().horizontalDistanceSqr() < 0.0036 ? State.THERE : State.WALKING;
		}
		if (++onStep > STUCK_TICKS || onStep % 5 == 1 && isBlocked(player)) return retry();

		Step next = path.get(index);
		if (doorDelay > 0) doorDelay--;
		if (next.cell().door() && openDoor(player, next.pos())) return State.WALKING;

		double dx = next.pos().getX() + 0.5 - player.getX();
		double dz = next.pos().getZ() + 0.5 - player.getZ();
		double away = Math.hypot(dx, dz);
		if (away > 0.05) body.move(dx, dz);
		double rise = next.cell().floor() - player.getY();
		if (player.isInWater()) {
			if (rise > -0.5) body.jump();
		} else if (player.onClimbable()) {
			if (rise > 0.1) body.jump();
		} else if (rise > Terrain.STEP && player.onGround() && (away < 1.2 || player.horizontalCollision)) {
			body.jump();
		}
		if (config.sprint && !goal.careful() && player.getFoodData().getFoodLevel() >= SPRINT_FROM_FOOD && isStraight()) body.sprint();
		return State.WALKING;
	}

	private State retry() {
		path = null;
		// Only if it got further since the last time.
		if (newGround > 3) retries = 0;
		newGround = 0;
		return ++retries > MOST_RETRIES ? stuck() : State.WALKING;
	}

	private double away(LocalPlayer player, int step) {
		BlockPos pos = path.get(step).pos();
		return Math.hypot(pos.getX() + 0.5 - player.getX(), pos.getZ() + 0.5 - player.getZ());
	}

	private boolean isAt(LocalPlayer player, int step, double within) {
		Cell cell = path.get(step).cell();
		double higher = player.getY() - cell.floor();
		boolean level = switch (cell.kind()) {
			case WATER -> player.isInWater() && Math.abs(higher) < 1.2;
			case LADDER -> Math.abs(higher) < 0.5;
			default -> player.onGround() && Math.abs(higher) < 0.3;
		};
		return level && away(player, step) < within;
	}

	/** Flat ground for a while, so running does not lead over an edge. */
	private boolean isStraight() {
		if (path.size() - index < 4) return false;
		for (int i = Math.max(0, index - 1); i < index + 3; i++) {
			Cell cell = path.get(i).cell();
			if (cell.kind() != Kind.STAND || cell.door() || cell.cost() > 0 || cell.soft() || Math.abs(cell.floor() - path.get(index).cell().floor()) > Terrain.STEP) return false;
		}
		return true;
	}

	/** Whether the next steps are no longer the way they were. */
	private boolean isBlocked(LocalPlayer player) {
		Terrain now = new Terrain(player.level());
		for (int i = index; i < Math.min(path.size(), index + LOOK_AHEAD); i++) {
			Cell was = path.get(i).cell();
			Cell is = now.at(path.get(i).pos());
			if (is.kind() != was.kind() || Math.abs(is.floor() - was.floor()) > 0.3) return true;
		}
		// It fell off or was pushed away.
		return player.onGround() && away(player, index) > 2.5;
	}

	/** Opens a closed door in the way. @return whether to wait for it */
	private boolean openDoor(LocalPlayer player, BlockPos feet) {
		for (BlockPos pos : List.of(feet, feet.above())) {
			BlockState state = player.level().getBlockState(pos);
			if (!Terrain.isDoor(state) || state.getValue(BlockStateProperties.OPEN)) continue;
			if (!pos.closerToCenterThan(player.getEyePosition(), 2.5)) return false;
			BlockHitResult seen = Sight.see(player.getEyePosition(), pos);
			if (seen == null) return false;
			body.look(seen.getLocation());
			BlockHitResult hit = Sight.crosshair();
			if (doorDelay == 0 && body.steadyFor() > 0 && hit != null && hit.getBlockPos().equals(pos)) {
				use(client, hit);
				doorDelay = 20;
				opened = pos;
			}
			return true;
		}
		return false;
	}

	/** Closes the door behind the player. @return whether to wait for it */
	private boolean closeDoor(LocalPlayer player) {
		BlockState state = player.level().getBlockState(opened);
		if (doorDelay > 0) doorDelay--;
		boolean through = !player.getBoundingBox().inflate(0.1).intersects(new AABB(opened));
		if (through && Terrain.isDoor(state) && state.getValue(BlockStateProperties.OPEN) && opened.closerToCenterThan(player.getEyePosition(), 3.5)) {
			// Still on this side.
			if (!guided && index < path.size() && path.subList(index, path.size()).stream().anyMatch(step -> step.pos().equals(opened) || step.pos().above().equals(opened))) return false;
			BlockHitResult seen = Sight.see(player.getEyePosition(), opened);
			if (seen != null) {
				body.look(seen.getLocation());
				BlockHitResult hit = Sight.crosshair();
				if (body.steadyFor() == 0 || hit == null || !hit.getBlockPos().equals(opened)) return ++onStep < STUCK_TICKS;
				use(client, hit);
			}
		} else if (!through) {
			return false;
		}
		opened = null;
		return false;
	}

	/** Right-clicks a block with what is in hand. */
	static boolean use(Minecraft client, BlockHitResult hit) {
		LocalPlayer player = client.player;
		ItemStack held = player.getMainHandItem();
		if (!(client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit) instanceof InteractionResult.Success)) return false;
		player.swing(InteractionHand.MAIN_HAND, held.getInteractAnimation(), false);
		return true;
	}

	/** Walks to the middle of the block the player stands on. @return whether they are there */
	boolean center(BlockPos pos, double within) {
		LocalPlayer player = client.player;
		double dx = pos.getX() + 0.5 - player.getX();
		double dz = pos.getZ() + 0.5 - player.getZ();
		if (Math.hypot(dx, dz) <= within) return player.getDeltaMovement().horizontalDistanceSqr() < 0.0036;
		body.move(dx, dz);
		if (Math.hypot(dx, dz) < 0.5) body.sneak();
		return false;
	}
}
