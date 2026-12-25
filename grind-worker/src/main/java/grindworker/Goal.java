package grindworker;

import java.util.Collection;
import java.util.Comparator;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Where to walk. */
public interface Goal {
	/** From further away the player can not reach it anyway. */
	double REACH = 5;
	/** The body and a block to each side, less a little as nobody stops exactly in the middle. */
	double PICKUP_WIDTH = 0.6 + 2 - 0.25;

	boolean reached(BlockPos feet);

	/** About how far it still is, never more than it really is. */
	double left(BlockPos feet);

	/**
	 * Places that will do.
	 *
	 * @param works tells the ones within that distance that really do, or null if all of them do
	 * @param anyHeight whether only x and z of the middle are known, as nobody has seen the ground there yet
	 */
	record Area(BlockPos middle, double within, Predicate<BlockPos> works, boolean anyHeight) {
		Area(BlockPos middle, double within, Predicate<BlockPos> works) {
			this(middle, within, works, false);
		}
	}

	/** Where it is, for Baritone, or null if that can't be said so simply. */
	default Area area() {
		return null;
	}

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
			public Area area() {
				return new Area(spot, within, null);
			}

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

	/** Where the player can stand to use this block. */
	static Goal reach(BlockPos block) {
		return where(block, REACH, feet -> !feet.equals(block) && Sight.see(eyes(feet), block) != null);
	}

	/** Where the player can stand to click this villager or other entity. */
	static Goal reach(Entity entity) {
		return where(entity.blockPosition(), REACH, feet -> !entity.getBoundingBox().intersects(new AABB(feet)) && Sight.see(eyes(feet), entity) != null);
	}

	/** Where the player can stand to pick this up. The game looks one block around the body and half a block up and down. */
	static Goal pickup(ItemEntity item) {
		AABB lies = item.getBoundingBox();
		return where(item.blockPosition(), 2.5, feet -> {
			Vec3 stands = Stance.on(feet, new Terrain(Minecraft.getInstance().level).at(feet).floor()).feet();
			return AABB.ofSize(stands.add(0, 0.9, 0), PICKUP_WIDTH, 2.6, PICKUP_WIDTH).intersects(lies);
		});
	}

	private static Vec3 eyes(BlockPos feet) {
		return Stance.on(feet, new Terrain(Minecraft.getInstance().level).at(feet).floor()).eyes();
	}

	/** The nearest of these spots. */
	static Goal any(Collection<BlockPos> spots) {
		Set<BlockPos> all = Set.copyOf(spots);
		return new Goal() {
			@Override
			public Area area() {
				BlockPos feet = Minecraft.getInstance().player.blockPosition();
				return all.stream().min(Comparator.comparingDouble(feet::distSqr)).map(nearest -> new Area(nearest, 0, null)).orElse(null);
			}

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
			public Area area() {
				return new Area(spot, within, works);
			}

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
