package autoreplant;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;

/** Trees that stand so close that their trunks touch, split into single trees. */
final class Patch {
	static final int SQUARE = 4;
	private static final int MOST_SPOTS = 4096;
	/** A trunk that was cut from below still hangs this far above the ground. */
	private static final int CUT_OFF = 6;

	private Patch() {}

	/**
	 * @param from a log on the ground
	 * @param foot whether a log of this wood stands on the ground there
	 * @param log whether a log of this wood is there
	 * @return the spots on the ground of every tree
	 */
	static List<List<BlockPos>> trees(BlockPos from, Predicate<BlockPos> foot, Predicate<BlockPos> log) {
		Set<BlockPos> spots = spots(from, foot);
		List<List<BlockPos>> trees = squares(spots, log);
		Set<BlockPos> rest = new HashSet<>(spots);
		trees.forEach(rest::removeAll);
		while (!rest.isEmpty()) trees.add(take(rest, rest.contains(from) ? from : rest.iterator().next()));
		return trees;
	}

	private static Set<BlockPos> spots(BlockPos from, Predicate<BlockPos> foot) {
		Set<BlockPos> found = new HashSet<>(Set.of(from));
		Deque<BlockPos> open = new ArrayDeque<>(found);
		while (!open.isEmpty() && found.size() < MOST_SPOTS) {
			BlockPos spot = open.poll();
			for (BlockPos near : BlockPos.betweenClosed(spot.offset(-1, -1, -1), spot.offset(1, 1, 1))) {
				if (found.contains(near) || !foot.test(near)) continue;
				found.add(near.immutable());
				open.add(near.immutable());
			}
		}
		return found;
	}

	/** Big trees next to each other all stand on one grid. The right one of the four has the most trunks in full squares, and needs the fewest squares for them. */
	private static List<List<BlockPos>> squares(Set<BlockPos> spots, Predicate<BlockPos> log) {
		List<List<BlockPos>> best = new ArrayList<>();
		long most = 0;
		for (int shift = 0; shift < SQUARE; shift++) {
			Set<BlockPos> corners = new HashSet<>();
			for (BlockPos spot : spots) corners.add(new BlockPos(spot.getX() - Math.floorMod(spot.getX() + shift % 2, 2), spot.getY(), spot.getZ() - Math.floorMod(spot.getZ() + shift / 2, 2)));
			List<List<BlockPos>> squares = new ArrayList<>();
			for (BlockPos corner : corners) {
				List<BlockPos> square = square(corner);
				if (square.stream().allMatch(spot -> spots.contains(spot) || isCutOff(spot, log))) squares.add(square);
			}
			// Hanging branches, as dark oaks have them, look like a trunk that was cut from below.
			long standing = squares.stream().flatMap(List::stream).filter(spots::contains).count();
			if (standing < most || standing == most && squares.size() >= best.size()) continue;
			most = standing;
			best = squares;
		}
		return best;
	}

	private static boolean isCutOff(BlockPos spot, Predicate<BlockPos> log) {
		for (int up = 1; up <= CUT_OFF; up++) if (log.test(spot.above(up))) return true;
		return false;
	}

	private static List<BlockPos> square(BlockPos corner) {
		return List.of(corner, corner.offset(1, 0, 0), corner.offset(0, 0, 1), corner.offset(1, 0, 1));
	}

	/** Removes the fullest 2x2 around this spot. */
	private static List<BlockPos> take(Set<BlockPos> rest, BlockPos spot) {
		List<BlockPos> best = List.of(spot);
		for (int x = -1; x <= 0; x++) {
			for (int z = -1; z <= 0; z++) {
				List<BlockPos> square = square(spot.offset(x, 0, z)).stream().filter(rest::contains).toList();
				if (square.size() > best.size()) best = square;
			}
		}
		best.forEach(rest::remove);
		return best;
	}

	/** The tree whose middle is the nearest, seen from above. */
	static List<BlockPos> owner(List<List<BlockPos>> trees, BlockPos log) {
		return trees.stream().min(Comparator.comparingDouble(tree -> distance(tree, log))).orElseThrow();
	}

	private static double distance(List<BlockPos> tree, BlockPos log) {
		double x = tree.stream().mapToInt(BlockPos::getX).average().orElseThrow() - log.getX();
		double z = tree.stream().mapToInt(BlockPos::getZ).average().orElseThrow() - log.getZ();
		return x * x + z * z;
	}
}
