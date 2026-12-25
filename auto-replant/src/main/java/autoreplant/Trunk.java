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
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

/** The bottom logs of one tree: a single one, or up to four for a thick trunk. They are planted together. */
final class Trunk {
	static final int SQUARE = 4;
	private static final int MAX_LOGS = 2048;
	private static final int LONG_AGO = 1000;
	/** Logs further away than this belong to some other tree. */
	private static final int MAX_WIDTH = 12;
	private static final List<String> LOG_ENDINGS = List.of("_log", "_stem");
	private static final List<String> SAPLING_ENDINGS = List.of("_sapling", "_propagule", "_fungus");

	final Block log;
	final Item sapling;
	final List<BlockPos> spots;
	/** Whether it is only planted as a whole square, because one sapling alone would become a thin tree. */
	final boolean onlySquare;
	final long started;
	int tries;
	long lastTry;
	boolean saidMissing;
	/** How much bone meal went into it. */
	int boneMeal;

	private Trunk(Block log, Item sapling, List<BlockPos> spots, long started) {
		this.log = log;
		this.sapling = sapling;
		this.spots = spots;
		this.onlySquare = onlySquare(sapling);
		this.started = started;
		this.lastTry = started - LONG_AGO;
	}

	/** What grows into this log, or null for anything that is not a tree trunk. */
	static Item sapling(BlockState state) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		// Stripped logs and logs lying on their side were put there by someone, or fell over.
		if (id.getPath().startsWith("stripped_") || !state.hasProperty(RotatedPillarBlock.AXIS) || state.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y) return null;
		for (String ending : LOG_ENDINGS) {
			if (!id.getPath().endsWith(ending)) continue;
			String wood = id.getPath().substring(0, id.getPath().length() - ending.length());
			for (String saplingEnding : SAPLING_ENDINGS) {
				Item item = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(id.getNamespace(), wood + saplingEnding));
				if (item != Items.AIR) return item;
			}
		}
		return null;
	}

	/** Spruce is only worth it as a big tree. */
	private static boolean onlySquare(Item sapling) {
		return sapling == Items.SPRUCE_SAPLING;
	}

	/** Whether a spot of a square was lost, so that it can't become a big tree any more. */
	boolean isBroken() {
		return onlySquare && spots.size() < SQUARE;
	}

	/** Whether a sapling can stand here, going by the block below. */
	static boolean canGrow(Item sapling, Level level, BlockPos pos) {
		return Block.byItem(sapling).defaultBlockState().canSurvive(level, pos);
	}

	/**
	 * Finds the trunks of the tree a log was just taken from.
	 *
	 * @param known spots that already belong to a trunk
	 * @param now the current tick
	 */
	static List<Trunk> of(Level level, BlockPos broken, BlockState log, Predicate<BlockPos> known, long now) {
		Item sapling = sapling(log);
		if (sapling == null) return List.of();
		if (onlySquare(sapling)) return squares(level, broken, log, sapling, known, now);
		Set<BlockPos> bottom = new HashSet<>();
		for (BlockPos pos : tree(level, broken, log.getBlock())) {
			boolean trunk = pos.equals(broken) || sapling(level.getBlockState(pos)) != null;
			if (trunk && !known.test(pos) && canGrow(sapling, level, pos)) bottom.add(pos);
		}
		List<Trunk> trunks = new ArrayList<>();
		// The broken log first, so it decides which logs go together.
		if (bottom.contains(broken)) trunks.add(new Trunk(log.getBlock(), sapling, takeSquare(bottom, broken), now));
		while (!bottom.isEmpty()) trunks.add(new Trunk(log.getBlock(), sapling, takeSquare(bottom, bottom.iterator().next()), now));
		return trunks;
	}

	/** Every full 2x2, also in a patch where big trees stand right next to each other. */
	private static List<Trunk> squares(Level level, BlockPos broken, BlockState log, Item sapling, Predicate<BlockPos> known, long now) {
		Predicate<BlockPos> isLog = pos -> pos.equals(broken) || level.getBlockState(pos).is(log.getBlock()) && sapling(level.getBlockState(pos)) != null;
		// Some spots of a patch may not have grown yet.
		Predicate<BlockPos> isFoot = pos -> isLog.test(pos) && canGrow(sapling, level, pos) || level.getBlockState(pos).is(Block.byItem(sapling));
		List<Trunk> trunks = new ArrayList<>();
		Set<BlockPos> seen = new HashSet<>();
		for (BlockPos pos : tree(level, broken, log.getBlock())) {
			if (seen.contains(pos) || !isFoot.test(pos)) continue;
			for (List<BlockPos> spots : Patch.trees(pos, isFoot, isLog)) {
				seen.addAll(spots);
				if (spots.size() == SQUARE && spots.stream().noneMatch(known) && spots.stream().anyMatch(isLog)) trunks.add(new Trunk(log.getBlock(), sapling, new ArrayList<>(spots), now));
			}
		}
		// The nearest last, because the first ones are forgotten first.
		trunks.sort(Comparator.comparingDouble(trunk -> -trunk.spots.getFirst().distSqr(broken)));
		return trunks;
	}

	/** All logs of the same kind that touch each other, corners included. */
	private static Set<BlockPos> tree(Level level, BlockPos start, Block log) {
		Set<BlockPos> found = new HashSet<>(Set.of(start));
		Deque<BlockPos> next = new ArrayDeque<>(found);
		while (!next.isEmpty() && found.size() < MAX_LOGS) {
			BlockPos from = next.poll();
			for (BlockPos near : BlockPos.betweenClosed(from.offset(-1, -1, -1), from.offset(1, 1, 1))) {
				if (Math.abs(near.getX() - start.getX()) > MAX_WIDTH || Math.abs(near.getZ() - start.getZ()) > MAX_WIDTH) continue;
				if (!level.getBlockState(near).is(log) || found.contains(near)) continue;
				BlockPos pos = near.immutable();
				found.add(pos);
				next.add(pos);
			}
		}
		return found;
	}

	private static List<BlockPos> square(BlockPos corner) {
		return List.of(corner, corner.offset(1, 0, 0), corner.offset(0, 0, 1), corner.offset(1, 0, 1));
	}

	/** Removes the fullest 2x2 around this log, so four logs that make one thick trunk stay together. */
	private static List<BlockPos> takeSquare(Set<BlockPos> bottom, BlockPos log) {
		List<BlockPos> best = List.of(log);
		for (int x = -1; x <= 0; x++) {
			for (int z = -1; z <= 0; z++) {
				List<BlockPos> square = square(log.offset(x, 0, z)).stream().filter(bottom::contains).toList();
				if (square.size() > best.size()) best = square;
			}
		}
		best.forEach(bottom::remove);
		return new ArrayList<>(best);
	}
}
