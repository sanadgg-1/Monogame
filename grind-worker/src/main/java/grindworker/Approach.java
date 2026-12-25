package grindworker;

import grindworker.Terrain.Cell;
import grindworker.Terrain.Kind;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Gets the player to where they can click something, with normal reach and a clear view.
 *
 * <p>First come the places from where it is in sight without standing exactly right, then those where only the
 * middle will do, and then those where the player has to stand at the edge of the block to look past something.
 * What does not work out is left alone and the next place gets its turn, until none is left. Villagers move, so
 * it then waits a little and looks again.
 */
public final class Approach {
	public enum State {
		/** On the way, or looking for a way. */
		COMING,
		/** It can be clicked from here. */
		THERE,
		/** There is no place to click it from. */
		HIDDEN,
		/** There are such places, but no way leads there. */
		CUT_OFF
	}

	/** What to click. */
	private interface Target {
		AABB box();

		BlockPos pos();

		double reach();

		/** Whether the player sees it from there. */
		boolean sees(Vec3 eyes);

		/** Whether nobody can stand there because of it. */
		boolean isIn(BlockPos feet);

		String inTheWay(Vec3 eyes);

		boolean isAlive();
	}

	/** Easy places first. */
	private enum Tier { ANYHOW, MIDDLE, EDGE }

	private static final int RANGE = 5;
	/** The middle of a block and places around it, as far as nobody falls off. */
	private static final double[] OFFSETS = {0, -0.2, 0.2, -0.4, 0.4};
	/** The walker stops within this distance of the middle. */
	private static final double LOOSE = 0.2;
	private static final double EXACT = 0.07;
	private static final double WIDTH = 0.6;
	/** Looking for places at the edges of blocks takes a while, so it is spread out. */
	private static final int CELLS_PER_TICK = 2;
	private static final int MOST_STEPPING = 40;
	/** So long it looks from a place before it takes another. */
	private static final int LOOK_TICKS = 6;
	/** How far something may have moved before all the places are worked out again. */
	private static final double MOVED = 0.7;
	private static final int REPLAN_TICKS = 20;
	/** How often it goes through all of the places, and how long it waits in between. */
	private static final int ROUNDS = 4;
	private static final int WAIT_TICKS = 30;
	private static final double CLOSE_BY = 3;
	/** So long it tries once it is close by. */
	private static final int MOST_TICKS = 20 * 60;
	/** The same for what is behind something and was not in sight from anywhere in all that time. */
	private static final int MOST_BLIND_TICKS = 20 * 30;
	/** A bigger place than this surely has a way out. */
	private static final int MOST_POCKET = 300;
	private static final int DEEPEST_FALL = 3;

	private final Minecraft client = Minecraft.getInstance();
	private final Walker walker;
	private final Body body;
	private final Target target;

	private Tier tier;
	/** Where to stand in which block. */
	private Map<BlockPos, Vec3> spots = Map.of();
	/** Blocks from where only a part of it may be in sight. Null before they were looked for. */
	private Deque<BlockPos> edges;
	private final Map<BlockPos, Vec3> found = new HashMap<>();
	/** Places from where it was not in sight after all. */
	private final Set<BlockPos> failed = new HashSet<>();
	/** Places that no way leads to. */
	private final Set<BlockPos> cutOff = new HashSet<>();
	/** Places from where nobody gets to where the player is, such as inside a pen, and those from where they do. */
	private final Set<BlockPos> pockets = new HashSet<>();
	private final Set<BlockPos> open = new HashSet<>();
	/** Whether it can't get any closer to wait. */
	private boolean closest;
	private Goal goal;
	private Vec3 plannedFor;
	private int sincePlanned;
	/** The place it stands at now, or null while it walks. */
	private BlockPos at;
	private int stepping;
	private int looking;
	private int waiting;
	private int rounds;
	/** Whether it has room to walk around, and may well come closer. */
	private boolean roams;
	private int ticks;
	private boolean gotThere;
	private boolean everInSight;
	/** Whether a click from here did not get there although it is in sight. */
	private boolean refused;

	Approach(Walker walker, Body body, Entity entity) {
		this(walker, body, of(entity));
	}

	/** Only places from where both can be clicked. */
	Approach(Walker walker, Body body, Entity entity, BlockPos block) {
		this(walker, body, both(of(entity), of(block)));
	}

	/** @param blocks any of them will do, such as both halves of a chest */
	Approach(Walker walker, Body body, BlockPos... blocks) {
		this(walker, body, of(blocks));
	}

	private static Target of(Entity entity) {
		return new Target() {
			@Override
			public AABB box() {
				return entity.getBoundingBox();
			}

			@Override
			public BlockPos pos() {
				return entity.blockPosition();
			}

			@Override
			public double reach() {
				return Sight.entityReach();
			}

			@Override
			public boolean sees(Vec3 eyes) {
				return Sight.see(eyes, entity) != null;
			}

			@Override
			public boolean isIn(BlockPos feet) {
				return entity.getBoundingBox().intersects(new AABB(feet));
			}

			@Override
			public String inTheWay(Vec3 eyes) {
				return Sight.inTheWay(eyes, entity);
			}

			@Override
			public boolean isAlive() {
				return true;
			}
		};
	}

	private static Target of(BlockPos... blocks) {
		return new Target() {
			@Override
			public AABB box() {
				return Arrays.stream(blocks).map(AABB::new).reduce(AABB::minmax).orElseThrow();
			}

			@Override
			public BlockPos pos() {
				return blocks[0];
			}

			@Override
			public double reach() {
				return Sight.reach();
			}

			@Override
			public boolean sees(Vec3 eyes) {
				return Arrays.stream(blocks).anyMatch(block -> Sight.see(eyes, block) != null);
			}

			@Override
			public boolean isIn(BlockPos feet) {
				return Arrays.asList(blocks).contains(feet);
			}

			@Override
			public String inTheWay(Vec3 eyes) {
				return "";
			}

			@Override
			public boolean isAlive() {
				return false;
			}
		};
	}

	private static Target both(Target one, Target other) {
		return new Target() {
			@Override
			public AABB box() {
				return one.box();
			}

			@Override
			public BlockPos pos() {
				return one.pos();
			}

			@Override
			public double reach() {
				return one.reach();
			}

			@Override
			public boolean sees(Vec3 eyes) {
				return one.sees(eyes) && other.sees(eyes);
			}

			@Override
			public boolean isIn(BlockPos feet) {
				return one.isIn(feet) || other.isIn(feet);
			}

			@Override
			public String inTheWay(Vec3 eyes) {
				return one.inTheWay(eyes);
			}

			@Override
			public boolean isAlive() {
				return one.isAlive();
			}
		};
	}

	private Approach(Walker walker, Body body, Target target) {
		this.walker = walker;
		this.body = body;
		this.target = target;
	}

	/** Where the eyes are when the player does not sneak. */
	private Vec3 eyes() {
		return client.player.position().add(0, client.player.getEyeHeight(Pose.STANDING), 0);
	}

	/** Whether it can be clicked from right here. */
	public boolean isThere() {
		return target.sees(eyes());
	}

	/** What is in front of it from the nearest place to stand, such as "Oak Trapdoor", or an empty string. */
	public String inTheWay() {
		Terrain terrain = new Terrain(client.level);
		Vec3 best = null;
		for (BlockPos pos : near(Set.of())) {
			Cell cell = terrain.at(pos);
			if (cell.kind() != Kind.STAND || target.isIn(pos) || isPocket(terrain, pos)) continue;
			Vec3 eyes = new Vec3(pos.getX() + 0.5, cell.floor() + client.player.getEyeHeight(Pose.STANDING), pos.getZ() + 0.5);
			if (best == null || target.box().distanceToSqr(eyes) < target.box().distanceToSqr(best)) best = eyes;
		}
		return target.inTheWay(best == null ? eyes() : best);
	}

	/** It is in sight, but a click does not get there. Takes another place next. */
	public void refuse() {
		failed.add(Terrain.feet(client.player.getX(), client.player.getY(), client.player.getZ()));
		leave();
		refused = true;
	}

	/** Call every tick until it is no longer coming. */
	public State go() {
		if (!refused && isThere()) {
			walker.reset();
			return State.THERE;
		}
		LocalPlayer player = client.player;
		if (closest || target.box().distanceToSqr(player.position()) < RANGE * RANGE) {
			ticks++;
			if (ticks > MOST_TICKS || ticks == MOST_BLIND_TICKS && !everInSight && !inTheWay().isEmpty()) return end();
		}
		sincePlanned++;
		if (plannedFor != null && sincePlanned > REPLAN_TICKS && target.box().getCenter().distanceTo(plannedFor) > MOVED) {
			failed.clear();
			tier = null;
			rounds = 0;
			closest = false;
			leave();
		}
		if (waiting > 0) return rest();
		if (at != null) {
			stand();
			return State.COMING;
		}
		if (goal == null && !plan()) return waiting > 0 || hasRounds() ? State.COMING : end();
		if (goal == null) return State.COMING;
		switch (walker.go(goal)) {
			case WALKING -> {}
			case STUCK -> {
				// No way leads to any of these.
				cutOff.addAll(spots.keySet());
				leave();
			}
			case THERE -> {
				gotThere = true;
				refused = false;
				at = Terrain.feet(player.getX(), player.getY(), player.getZ());
				stepping = looking = 0;
			}
		}
		return State.COMING;
	}

	private boolean hasRounds() {
		return roams || rounds < ROUNDS;
	}

	private State end() {
		walker.reset();
		return !gotThere && !cutOff.isEmpty() ? State.CUT_OFF : State.HIDDEN;
	}

	/** Goes on with another place. */
	private void leave() {
		at = null;
		goal = null;
		spots = Map.of();
		walker.reset();
	}

	/** Steps to the exact spot in this block, and looks from there. */
	private void stand() {
		LocalPlayer player = client.player;
		Vec3 spot = spots.get(at);
		body.look(target.box().getCenter());
		if (spot != null && ++stepping < MOST_STEPPING) {
			double dx = spot.x - player.getX();
			double dz = spot.z - player.getZ();
			if (Math.hypot(dx, dz) > EXACT) {
				body.move(dx, dz);
				// Slowly, and never over an edge.
				body.sneak();
				return;
			}
		}
		if (++looking < LOOK_TICKS) return;
		failed.add(at);
		leave();
	}

	/** Nothing worked, but it may move. */
	private State rest() {
		if (--waiting == 0) {
			failed.clear();
			pockets.clear();
			open.clear();
			tier = null;
			leave();
			return State.COMING;
		}
		if (!closest && target.box().distanceToSqr(client.player.position()) > CLOSE_BY * CLOSE_BY) {
			if (goal == null) goal = Goal.near(target.pos(), CLOSE_BY + 1);
			if (walker.go(goal) != Walker.State.WALKING) closest = true;
			// Not in the middle of the way.
			if (waiting == 1 && !closest && target.box().distanceToSqr(client.player.position()) < 4 * RANGE * RANGE) waiting++;
		} else {
			body.look(target.box().getCenter());
		}
		return State.COMING;
	}

	/** Picks the places to go to next. @return false if there are none left */
	private boolean plan() {
		if (tier == null) {
			tier = Tier.ANYHOW;
			edges = null;
			plannedFor = target.box().getCenter();
			sincePlanned = 0;
			roams = target.isAlive() && !ways(new Terrain(client.level), target.pos()).isEmpty();
		}
		Terrain terrain = new Terrain(client.level);
		if (tier == Tier.EDGE) return planEdges(terrain);
		Map<BlockPos, Vec3> loose = new HashMap<>();
		Map<BlockPos, Vec3> middle = new HashMap<>();
		for (BlockPos pos : near(failed)) {
			Cell cell = terrain.at(pos);
			if (cell.kind() != Kind.STAND || target.isIn(pos) || isPocket(terrain, pos)) continue;
			Vec3 feet = new Vec3(pos.getX() + 0.5, cell.floor(), pos.getZ() + 0.5);
			if (!sees(feet)) continue;
			(isLoose(feet) ? loose : middle).put(pos, feet);
		}
		if (!loose.isEmpty()) return take(Tier.ANYHOW, loose);
		if (!middle.isEmpty()) return take(Tier.MIDDLE, middle);
		tier = Tier.EDGE;
		// Another part of the same block may do.
		failed.clear();
		return true;
	}

	private boolean take(Tier tier, Map<BlockPos, Vec3> spots) {
		this.tier = tier;
		everInSight = true;
		this.spots = Map.copyOf(spots);
		goal = Goal.where(target.pos(), RANGE, this.spots::containsKey);
		return true;
	}

	/** Blocks close enough to it, without those that failed. */
	private List<BlockPos> near(Set<BlockPos> failed) {
		List<BlockPos> near = new ArrayList<>();
		BlockPos middle = target.pos();
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-RANGE, -RANGE, -RANGE), middle.offset(RANGE, RANGE, RANGE))) {
			if (pos.distSqr(middle) > RANGE * RANGE || failed.contains(pos) || cutOff.contains(pos)) continue;
			// Where the eyes may be, with a little more for slabs and the edges of the block.
			AABB eyes = AABB.ofSize(Vec3.atBottomCenterOf(pos).add(0, client.player.getEyeHeight(Pose.STANDING), 0), 0.8, 1, 0.8);
			if (apart(eyes, target.box()) <= target.reach()) near.add(pos.immutable());
		}
		return near;
	}

	/** Whether nobody gets from here to where the player is, such as in a pen with the villager. The player would be trapped there too. */
	private boolean isPocket(Terrain terrain, BlockPos from) {
		if (open.contains(from)) return false;
		if (pockets.contains(from)) return true;
		BlockPos player = Walker.start(client.player);
		Set<BlockPos> seen = new HashSet<>(Set.of(from));
		Deque<BlockPos> next = new ArrayDeque<>(seen);
		while (!next.isEmpty()) {
			BlockPos pos = next.poll();
			if (pos.equals(player) || open.contains(pos) || seen.size() > MOST_POCKET) {
				open.addAll(seen);
				return false;
			}
			for (BlockPos beside : ways(terrain, pos)) if (seen.add(beside)) next.add(beside);
		}
		pockets.addAll(seen);
		return true;
	}

	/** Where a player could get to from here with one step, a jump or a fall. */
	private static List<BlockPos> ways(Terrain terrain, BlockPos pos) {
		Cell cell = terrain.at(pos);
		List<BlockPos> ways = new ArrayList<>();
		if (cell.kind() == Kind.LADDER || cell.kind() == Kind.WATER) for (BlockPos way : List.of(pos.above(), pos.below())) if (isOpen(terrain, way)) ways.add(way);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos beside = pos.relative(side);
			if (isOpen(terrain, beside.above()) && terrain.at(beside.above()).kind() != Kind.AIR && isOpen(terrain, pos.above())) ways.add(beside.above());
			if (!isOpen(terrain, beside) || !terrain.isOpenBetween(pos, side, cell.floor())) continue;
			for (int fall = 0; fall <= DEEPEST_FALL && isOpen(terrain, beside.below(fall)); fall++) {
				if (terrain.at(beside.below(fall)).kind() == Kind.AIR) continue;
				ways.add(beside.below(fall));
				break;
			}
		}
		return ways;
	}

	private static boolean isOpen(Terrain terrain, BlockPos pos) {
		return terrain.at(pos).kind() != Kind.WALL;
	}

	private static double apart(AABB one, AABB other) {
		double x = Math.max(0, Math.max(one.minX - other.maxX, other.minX - one.maxX));
		double y = Math.max(0, Math.max(one.minY - other.maxY, other.minY - one.maxY));
		double z = Math.max(0, Math.max(one.minZ - other.maxZ, other.minZ - one.maxZ));
		return Math.sqrt(x * x + y * y + z * z);
	}

	private boolean sees(Vec3 feet) {
		return target.sees(feet.add(0, client.player.getEyeHeight(Pose.STANDING), 0));
	}

	/** Whether it does not matter where exactly the player stops. */
	private boolean isLoose(Vec3 feet) {
		return sees(feet.add(LOOSE, 0, 0)) && sees(feet.add(-LOOSE, 0, 0)) && sees(feet.add(0, 0, LOOSE)) && sees(feet.add(0, 0, -LOOSE));
	}

	/** Looks for places at the edges of blocks, a few blocks at a time. */
	private boolean planEdges(Terrain terrain) {
		if (edges == null) {
			edges = new ArrayDeque<>();
			for (BlockPos pos : near(failed)) if (terrain.at(pos).kind() == Kind.STAND && !target.isIn(pos) && !isPocket(terrain, pos)) edges.add(pos);
			found.clear();
		}
		for (int i = 0; i < CELLS_PER_TICK && !edges.isEmpty(); i++) {
			BlockPos pos = edges.poll();
			Vec3 best = bestIn(new Vec3(pos.getX() + 0.5, terrain.at(pos).floor(), pos.getZ() + 0.5));
			if (best != null) found.put(pos, best);
		}
		if (!edges.isEmpty()) return true;
		found.keySet().removeAll(failed);
		if (!found.isEmpty()) return take(Tier.EDGE, found);
		rounds++;
		tier = null;
		if (hasRounds()) waiting = WAIT_TICKS;
		return false;
	}

	/** The spot in this block with the most room for mistakes, or null if it is not in sight from anywhere in it. */
	private Vec3 bestIn(Vec3 middle) {
		List<Vec3> good = new ArrayList<>();
		for (double x : OFFSETS) {
			for (double z : OFFSETS) {
				Vec3 feet = middle.add(x, 0, z);
				AABB there = AABB.ofSize(feet.add(0, Terrain.HEIGHT / 2 + 0.01, 0), WIDTH, Terrain.HEIGHT, WIDTH);
				if (client.level.noBlockCollision(client.player, there) && sees(feet)) good.add(feet);
			}
		}
		Vec3 best = null;
		double most = 0;
		for (Vec3 spot : good) {
			double score = good.stream().filter(other -> other.distanceToSqr(spot) < 0.09).count() - spot.distanceTo(middle);
			if (best == null || score > most) {
				best = spot;
				most = score;
			}
		}
		return best;
	}
}
