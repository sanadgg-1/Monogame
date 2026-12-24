package grindworker;

import grindworker.PathFinder.Step;
import grindworker.Terrain.Cell;
import grindworker.Terrain.Kind;
import java.util.List;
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

	Walker(Config config, Body body) {
		this.config = config;
		this.body = body;
	}

	/** Forgets the way. */
	public void reset() {
		goal = null;
		search = null;
		path = null;
		opened = null;
	}

	/** Call every tick with the same goal until it is no longer walking. */
	public State go(Goal to) {
		if (to != goal) {
			reset();
			goal = to;
			retries = 0;
			closest = Double.POSITIVE_INFINITY;
		}
		LocalPlayer player = client.player;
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
			if (index > 3) retries = 0;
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
			if (index < path.size() && path.subList(index, path.size()).stream().anyMatch(step -> step.pos().equals(opened) || step.pos().above().equals(opened))) return false;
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
