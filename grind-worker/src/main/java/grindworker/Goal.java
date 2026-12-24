package grindworker;

import java.util.Collection;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;

/** Where to walk. */
public interface Goal {
	boolean reached(BlockPos feet);

	/** About how far it still is, never more than it really is. */
	double left(BlockPos feet);

	/** Whether to take only ways that also lead back, and no run-up, such as on top of a building. */
	default boolean careful() {
		return false;
	}

	/** The same goal, but carefully. */
	static Goal carefully(Goal goal) {
		return new Goal() {
			@Override
			public boolean reached(BlockPos feet) {
				return goal.reached(feet);
			}

			@Override
			public double left(BlockPos feet) {
				return goal.left(feet);
			}

			@Override
			public boolean careful() {
				return true;
			}
		};
	}

	/** Any place within some blocks of a spot. */
	static Goal near(BlockPos spot, double within) {
		return new Goal() {
			@Override
			public boolean reached(BlockPos feet) {
				return feet.distSqr(spot) <= within * within;
			}

			@Override
			public double left(BlockPos feet) {
				return Math.max(0, Math.sqrt(feet.distSqr(spot)) - within);
			}
		};
	}

	/** The nearest of these spots. */
	static Goal any(Collection<BlockPos> spots) {
		Set<BlockPos> all = Set.copyOf(spots);
		return new Goal() {
			@Override
			public boolean reached(BlockPos feet) {
				return all.contains(feet);
			}

			@Override
			public double left(BlockPos feet) {
				double least = Double.MAX_VALUE;
				for (BlockPos spot : all) least = Math.min(least, feet.distSqr(spot));
				return Math.sqrt(least);
			}
		};
	}

	/** The nearest place around a spot from where something works. The test only runs within that distance. */
	static Goal where(BlockPos spot, double within, Predicate<BlockPos> works) {
		Goal near = near(spot, within);
		return new Goal() {
			@Override
			public boolean reached(BlockPos feet) {
				return near.reached(feet) && works.test(feet);
			}

			@Override
			public double left(BlockPos feet) {
				return near.left(feet);
			}
		};
	}
}
