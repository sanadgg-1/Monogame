package gsetrunner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** Finds free places for a block. */
final class Room {
	private static final int HEIGHT = 1;

	private Room() {}

	/** Places on solid ground that nothing stands in, nearest to the middle first. */
	static List<BlockPos> around(BlockPos middle, int range) {
		Level level = Minecraft.getInstance().level;
		List<BlockPos> free = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-range, -HEIGHT, -range), middle.offset(range, HEIGHT, range))) {
			if (level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir() && level.getBlockState(pos.below()).isCollisionShapeFullBlock(level, pos.below())
					&& level.getEntities(null, new AABB(pos)).isEmpty()) free.add(pos.immutable());
		}
		// Right under the player's nose it would be in the way.
		free.removeIf(pos -> pos.distSqr(middle) < 2);
		free.sort(Comparator.comparingDouble(pos -> pos.distSqr(middle)));
		return free;
	}
}
