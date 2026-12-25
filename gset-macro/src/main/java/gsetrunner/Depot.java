package gsetrunner;

import grindworker.Chests;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;

/** The barrels beside the workstations. Books, gear and whatever else the next step has no use for wait there. */
final class Depot {
	private static final int RANGE = 7;
	private static final int HEIGHT = 4;

	private final BlockPos middle;
	/** Chests that are for something else. */
	private final Set<BlockPos> others;
	/** From when they were last in sight. */
	private List<BlockPos> chests = List.of();

	/** @param middle of the workshop, or null @param others the wood chest and the stash chest */
	Depot(BlockPos middle, List<BlockPos> others) {
		this.middle = middle;
		this.others = Set.copyOf(others);
	}

	BlockPos middle() {
		return middle;
	}

	/** Whether it is close enough to know what stands there. */
	boolean isSeen() {
		return middle != null && level().isLoaded(middle);
	}

	/** The nearest first. Chests only count where no barrel stands. */
	List<BlockPos> chests() {
		if (!isSeen()) return chests;
		Set<BlockPos> taken = new HashSet<>();
		for (BlockPos other : others) if (level().isLoaded(other)) taken.add(Chests.main(level(), other));
		Set<BlockPos> barrels = new HashSet<>();
		Set<BlockPos> rest = new HashSet<>();
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-RANGE, -HEIGHT, -RANGE), middle.offset(RANGE, HEIGHT, RANGE))) {
			if (!Chests.isChest(level().getBlockState(pos))) continue;
			BlockPos main = Chests.main(level(), pos.immutable());
			if (!taken.contains(main)) (level().getBlockState(pos).getBlock() instanceof BarrelBlock ? barrels : rest).add(main);
		}
		chests = (barrels.isEmpty() ? rest : barrels).stream().sorted(Comparator.comparingDouble(middle::distSqr)).toList();
		return chests;
	}

	private static Level level() {
		return Minecraft.getInstance().level;
	}
}
