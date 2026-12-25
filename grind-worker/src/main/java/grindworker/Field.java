package grindworker;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where big spruces grow side by side: a rectangle of podzol with air, sand or anything else around it.
 *
 * @param corner the spot with the lowest x and z, on top of the podzol
 */
public record Field(BlockPos corner, int width, int depth) {
	private static final int MOST_SPOTS = 4096;
	private static final int HEIGHT = 12;
	/** As much of a field has to be podzol, if a few spots are plain dirt. */
	private static final double MOSTLY = 0.9;

	/** How many saplings fill it. */
	public int size() {
		return width * depth;
	}

	/** Whether big trees fill it without a rest. */
	boolean isEven() {
		return width % 2 == 0 && depth % 2 == 0;
	}

	public List<BlockPos> spots() {
		List<BlockPos> spots = new ArrayList<>();
		for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++) spots.add(corner.offset(x, 0, z));
		return spots;
	}

	/** The spots of every tree. */
	List<List<BlockPos>> trees() {
		List<List<BlockPos>> trees = new ArrayList<>();
		for (int z = 0; z + 1 < depth; z += 2) for (int x = 0; x + 1 < width; x += 2) trees.add(Patch.square(corner.offset(x, 0, z)));
		return trees;
	}

	boolean contains(BlockPos spot) {
		return spot.getY() == corner.getY() && spot.getX() >= corner.getX() && spot.getX() < corner.getX() + width && spot.getZ() >= corner.getZ() && spot.getZ() < corner.getZ() + depth;
	}

	/** Which part of the trees has grown, from 0 to 1. */
	public double grown(Level level) {
		return (double) trees().stream().filter(tree -> tree.stream().anyMatch(spot -> level.getBlockState(spot).is(BlockTags.LOGS))).count() / Math.max(1, trees().size());
	}

	/** Such as "6 x 4". */
	public String describe() {
		return width + " x " + depth;
	}

	private static boolean isSoil(BlockState state) {
		return state.is(BlockTags.SUPPORTS_VEGETATION) && !state.is(Blocks.FARMLAND);
	}

	/** The field around a trunk or sapling, or null if the ground there is no such rectangle, as in a forest. */
	static Field at(Level level, BlockPos spot) {
		BlockPos ground = spot.below();
		// The block under a trunk may have turned into dirt.
		BlockPos podzol = BlockPos.betweenClosedStream(ground.offset(-2, 0, -2), ground.offset(2, 0, 2)).filter(near -> isPodzol(level, near)).map(BlockPos::immutable).min(Comparator.comparingDouble(ground::distSqr)).orElse(null);
		if (podzol == null) return null;
		Set<BlockPos> brown = flood(podzol, near -> isPodzol(level, near));
		Field field = around(brown);
		if (field.size() == brown.size()) return field.isBig() ? field : null;
		Set<BlockPos> soil = flood(ground, near -> isSoil(level.getBlockState(near)));
		Field all = around(soil);
		if (all.size() == soil.size() && all.isBig()) return all;
		// A tree in the wild makes a round patch, so its corners are missing.
		BlockPos far = field.corner.offset(field.width - 1, -1, field.depth - 1);
		BlockPos near = field.corner.below();
		boolean corners = brown.contains(near) && brown.contains(far) && brown.contains(new BlockPos(near.getX(), near.getY(), far.getZ())) && brown.contains(new BlockPos(far.getX(), near.getY(), near.getZ()));
		return field.isBig() && corners && brown.size() >= MOSTLY * field.size() && field.spots().stream().allMatch(any -> isSoil(level.getBlockState(any.below()))) ? field : null;
	}

	/** The nearest field of spruces, grown or not, or null. */
	public static Field near(Level level, BlockPos around, int range) {
		List<BlockPos> podzol = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(around.offset(-range, -HEIGHT, -range), around.offset(range, HEIGHT, range))) {
			if (isPodzol(level, pos)) podzol.add(pos.immutable());
		}
		podzol.sort(Comparator.comparingDouble(pos -> pos.distSqr(around)));
		Set<BlockPos> seen = new HashSet<>();
		for (BlockPos pos : podzol) {
			if (seen.contains(pos)) continue;
			seen.addAll(flood(pos, near -> isPodzol(level, near)));
			Field field = at(level, pos.above());
			if (field != null && field.isEven()) return field;
		}
		return null;
	}

	private boolean isBig() {
		return width >= 2 && depth >= 2;
	}

	private static boolean isPodzol(Level level, BlockPos pos) {
		return level.getBlockState(pos).is(Blocks.PODZOL);
	}

	/** Everything at the same height that touches side by side. */
	private static Set<BlockPos> flood(BlockPos from, Predicate<BlockPos> belongs) {
		Set<BlockPos> found = new HashSet<>(Set.of(from));
		Deque<BlockPos> open = new ArrayDeque<>(found);
		while (!open.isEmpty() && found.size() < MOST_SPOTS) {
			BlockPos pos = open.poll();
			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos next = pos.relative(side);
				if (!found.contains(next) && belongs.test(next)) {
					found.add(next);
					open.add(next);
				}
			}
		}
		return found;
	}

	/** The smallest rectangle around these blocks. */
	private static Field around(Set<BlockPos> ground) {
		int x = ground.stream().mapToInt(BlockPos::getX).min().orElseThrow();
		int z = ground.stream().mapToInt(BlockPos::getZ).min().orElseThrow();
		int width = ground.stream().mapToInt(BlockPos::getX).max().orElseThrow() - x + 1;
		int depth = ground.stream().mapToInt(BlockPos::getZ).max().orElseThrow() - z + 1;
		return new Field(new BlockPos(x, ground.iterator().next().getY() + 1, z), width, depth);
	}
}
