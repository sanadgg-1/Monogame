package grindworker;

import grindworker.Terrain.Cell;
import grindworker.Terrain.Kind;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Looks for the cheapest way that does not hurt, a part of it every tick. */
final class PathFinder {
	/** One block of the way. */
	record Step(BlockPos pos, Cell cell) {}

	private static final class Node implements Comparable<Node> {
		final BlockPos pos;
		final Cell cell;
		Node from;
		double cost = Double.POSITIVE_INFINITY;
		double left;
		boolean done;

		Node(BlockPos pos, Cell cell) {
			this.pos = pos;
			this.cell = cell;
		}

		@Override
		public int compareTo(Node other) {
			return Double.compare(cost + left, other.cost + other.left);
		}
	}

	private static final int MOST_NODES = 40_000;
	private static final long NANOS_PER_TICK = 8_000_000;
	/** Falling this far does not hurt. */
	private static final int DROP = 3;
	private static final double DIAGONAL = Math.sqrt(2);

	private final Terrain terrain;
	private final Goal goal;
	private final Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
	private final PriorityQueue<Node> open = new PriorityQueue<>();
	private Node found;
	/** Where the player gets closest, if there is no way to the goal. */
	private Node closest;
	private int visited;

	PathFinder(Terrain terrain, BlockPos start, Goal goal) {
		this.terrain = terrain;
		this.goal = goal;
		Cell cell = terrain.at(start);
		// The player may hang over an edge or stand in a doorway.
		if (cell.kind() == Kind.WALL || cell.kind() == Kind.AIR) cell = new Cell(Kind.STAND, start.getY(), 0, false, false);
		Node node = new Node(start, cell);
		node.cost = 0;
		node.left = goal.left(start);
		nodes.put(start.asLong(), node);
		open.add(node);
		closest = node;
	}

	/** Searches for a few milliseconds. @return whether the search is over */
	boolean run() {
		long end = System.nanoTime() + NANOS_PER_TICK;
		while (System.nanoTime() < end) {
			Node node = open.poll();
			if (node == null || visited > MOST_NODES) return true;
			if (node.done) continue;
			node.done = true;
			visited++;
			if (goal.reached(node.pos)) {
				found = node;
				return true;
			}
			if (node.left < closest.left) closest = node;
			visit(node);
		}
		return false;
	}

	/** Searches to the end, for short ways. @return whether there is one */
	boolean runAll(int most) {
		while (visited < most && found == null && !open.isEmpty()) run();
		return isFound();
	}

	boolean isFound() {
		return found != null;
	}

	/** Every block from the start on, to the goal or as close as it gets. */
	List<Step> path() {
		List<Step> path = new ArrayList<>();
		for (Node node = found == null ? closest : found; node != null; node = node.from) path.add(new Step(node.pos, node.cell));
		Collections.reverse(path);
		return path;
	}

	private void visit(Node node) {
		BlockPos pos = node.pos;
		Cell cell = node.cell;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos next = pos.relative(side);
			Cell there = terrain.at(next);
			switch (there.kind()) {
				case STAND, LADDER -> {
					double rise = there.floor() - cell.floor();
					if (!terrain.isOpenBetween(pos, side, Math.max(there.floor(), cell.floor()))) continue;
					if (cell.kind() == Kind.WATER || cell.kind() == Kind.LADDER || rise <= Terrain.STEP || rise <= Terrain.JUMP && canRise(pos, cell, there.floor())) reach(node, next, there, 1);
				}
				case WATER -> {
					if (terrain.isOpenBetween(pos, side, Math.max(there.floor(), cell.floor()))) reach(node, next, there, 1);
				}
				case AIR -> {
					if (terrain.isOpenBetween(pos, side, cell.floor())) fall(node, next);
				}
				case WALL -> climb(node, next.above(), side);
			}
		}
		if (cell.kind() == Kind.LADDER) {
			Cell above = terrain.at(pos.above());
			if (above.kind() == Kind.LADDER) reach(node, pos.above(), above, 1.5);
			// Off the top of the ladder.
			else if (above.kind() == Kind.AIR || above.kind() == Kind.STAND) for (Direction side : Direction.Plane.HORIZONTAL) climb(node, pos.above().relative(side), side);
			Cell below = terrain.at(pos.below());
			if (below.kind() == Kind.LADDER || below.kind() == Kind.WATER) reach(node, pos.below(), below, 1.5);
		}
		if (cell.kind() != Kind.STAND) return;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			Direction other = side.getClockWise();
			BlockPos next = pos.relative(side).relative(other);
			Cell there = terrain.at(next);
			if (there.kind() != Kind.STAND || there.door() || Math.abs(there.floor() - cell.floor()) > 0.5) continue;
			double floor = Math.max(there.floor(), cell.floor());
			if (isOpen(pos.relative(side), cell) && isOpen(pos.relative(other), cell) && terrain.isOpenBetween(pos, side, floor) && terrain.isOpenBetween(pos, other, floor)
					&& terrain.isOpenBetween(pos.relative(side), other, floor) && terrain.isOpenBetween(pos.relative(other), side, floor)) reach(node, next, there, DIAGONAL);
		}
	}

	private boolean isOpen(BlockPos pos, Cell from) {
		Cell cell = terrain.at(pos);
		return !cell.door() && (cell.kind() == Kind.AIR || cell.kind() == Kind.STAND && cell.floor() - from.floor() < 0.5);
	}

	/** Whether there is room above the player for a jump to this height. */
	private boolean canRise(BlockPos pos, Cell cell, double floor) {
		return terrain.isFree(pos, cell.floor() + Terrain.SMALLEST_RISE, floor + Terrain.HEIGHT);
	}

	private void climb(Node node, BlockPos next, Direction side) {
		Cell there = terrain.at(next);
		if (there.kind() != Kind.STAND && there.kind() != Kind.LADDER) return;
		double rise = there.floor() - node.cell.floor();
		double most = node.cell.kind() == Kind.WATER ? 1 : Terrain.JUMP;
		if (rise <= most && terrain.isOpenBetween(node.pos, side, there.floor()) && canRise(node.pos, node.cell, there.floor())) reach(node, next, there, 2);
	}

	private void fall(Node node, BlockPos next) {
		int most = goal.careful() ? 1 : DROP;
		for (int down = 1; down <= most + 1; down++) {
			BlockPos pos = next.below(down);
			Cell cell = terrain.at(pos);
			if (cell.kind() == Kind.AIR) continue;
			if (cell.kind() == Kind.WALL) return;
			double drop = node.cell.floor() - cell.floor();
			if (cell.kind() == Kind.STAND && (drop > most + 0.1 || cell.soft() && drop > 0.5)) return;
			reach(node, pos, cell, 1 + down * 0.5);
			return;
		}
	}

	private void reach(Node from, BlockPos pos, Cell cell, double cost) {
		Node node = nodes.computeIfAbsent(pos.asLong(), any -> new Node(pos, cell));
		double total = from.cost + cost + cell.cost();
		if (node.done || total >= node.cost) return;
		if (node.cost == Double.POSITIVE_INFINITY) node.left = goal.left(pos);
		node.cost = total;
		node.from = from;
		open.remove(node);
		open.add(node);
	}
}
