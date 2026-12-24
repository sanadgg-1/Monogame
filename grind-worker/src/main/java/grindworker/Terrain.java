package grindworker;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Where a player can stand, swim or climb. Reads each block once and remembers it, so make a new one after a change. */
final class Terrain {
	enum Kind { WALL, AIR, STAND, WATER, LADDER }

	/**
	 * @param floor how high the feet are
	 * @param cost what it costs on top of the way itself, for places better walked around
	 * @param door whether a closed door has to be opened first
	 * @param soft whether falling on it ruins it
	 */
	record Cell(Kind kind, double floor, double cost, boolean door, boolean soft) {}

	/** What the player steps over without a jump. */
	static final double STEP = 0.6;
	static final double JUMP = 1.25;
	static final double HEIGHT = 1.8;
	/** The player is this far from the sides of a block when they stand in its middle. */
	private static final double EDGE = 0.2;
	private static final double SMALL = 1e-4;
	/** Enough to leave the floor out of a check. */
	static final double SMALLEST_RISE = 0.01;
	/** Higher things in a block are a wall, lower ones are walked on. */
	private static final double LOW = 0.7;

	private static final Cell WALL = new Cell(Kind.WALL, 0, 0, false, false);

	final Level level;
	private final Long2ObjectOpenHashMap<Cell> cells = new Long2ObjectOpenHashMap<>();

	Terrain(Level level) {
		this.level = level;
	}

	/** The block that a player with these feet stands in, also on farmland and slabs. */
	static BlockPos feet(double x, double y, double z) {
		return BlockPos.containing(x, y + 0.2, z);
	}

	Cell at(BlockPos pos) {
		return cells.computeIfAbsent(pos.asLong(), any -> look(pos));
	}

	private Cell look(BlockPos pos) {
		if (!level.isLoaded(pos) || level.isOutsideBuildHeight(pos)) return WALL;
		BlockState here = opened(level.getBlockState(pos));
		BlockState above = opened(level.getBlockState(pos.above()));
		if (isDanger(here) || isDanger(above)) return WALL;
		boolean door = here != level.getBlockState(pos) || above != level.getBlockState(pos.above());
		if (here.getFluidState().is(FluidTags.WATER)) {
			if (above.getFluidState().is(FluidTags.WATER) || !isFree(pos, pos.getY(), pos.getY() + HEIGHT)) return WALL;
			return new Cell(Kind.WATER, pos.getY() + 0.3, 1.5 + nearDanger(pos), door, false);
		}
		if (here.is(BlockTags.CLIMBABLE) && isFree(pos, pos.getY(), pos.getY() + HEIGHT)) return new Cell(Kind.LADDER, pos.getY(), 0.5 + nearDanger(pos), door, false);

		double inside = top(shape(here, pos));
		if (inside > LOW) return WALL;
		BlockPos under = pos.below();
		BlockState ground = level.getBlockState(under);
		double floor = pos.getY() + inside;
		if (inside == 0) {
			double top = top(shape(ground, under));
			if (top > 1) return WALL;
			if (top <= LOW) return isFree(pos, pos.getY(), pos.getY() + HEIGHT) ? new Cell(Kind.AIR, pos.getY(), 0, door, false) : WALL;
			floor = under.getY() + top;
		}
		if (isHot(ground) || !isFree(pos, floor, floor + HEIGHT)) return WALL;
		double cost = nearDanger(pos) + (door ? 3 : 0);
		if (here.getBlock() instanceof BasePressurePlateBlock || here.is(Blocks.TRIPWIRE)) cost += 20;
		if (ground.is(Blocks.SOUL_SAND) || ground.is(Blocks.HONEY_BLOCK)) cost += 1;
		if (ground.is(Blocks.SCULK_SENSOR) || ground.is(Blocks.CALIBRATED_SCULK_SENSOR) || ground.is(Blocks.SCULK_SHRIEKER)) cost += 20;
		return new Cell(Kind.STAND, floor, cost, door, ground.getBlock() instanceof FarmlandBlock);
	}

	/** Whether the player fits between these heights in the middle of a block. */
	boolean isFree(BlockPos pos, double from, double to) {
		for (int y = (int) Math.floor(from + SMALL) - 1; y < to - SMALL; y++) {
			BlockPos at = new BlockPos(pos.getX(), y, pos.getZ());
			BlockState state = opened(level.getBlockState(at));
			if (state.isAir()) continue;
			for (AABB box : shape(state, at).toAabbs()) if (isInMiddle(box) && y + box.minY < to - SMALL && y + box.maxY > from + SMALL) return false;
		}
		return true;
	}

	private VoxelShape shape(BlockState state, BlockPos pos) {
		return state.getCollisionShape(level, pos);
	}

	private static double top(VoxelShape shape) {
		double top = 0;
		for (AABB box : shape.toAabbs()) if (isInMiddle(box)) top = Math.max(top, box.maxY);
		return top;
	}

	private static boolean isInMiddle(AABB box) {
		return box.maxX > EDGE + SMALL && box.minX < 1 - EDGE - SMALL && box.maxZ > EDGE + SMALL && box.minZ < 1 - EDGE - SMALL;
	}

	/** Doors that open by hand count as open. */
	private static BlockState opened(BlockState state) {
		return isDoor(state) ? state.setValue(BlockStateProperties.OPEN, true) : state;
	}

	static boolean isDoor(BlockState state) {
		return DoorBlock.isWoodenDoor(state) || state.getBlock() instanceof FenceGateBlock;
	}

	private double nearDanger(BlockPos pos) {
		double cost = 0;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (isDanger(level.getBlockState(pos.relative(side))) || isLava(level.getBlockState(pos.relative(side).below()))) cost += 8;
		}
		return isLava(level.getBlockState(pos.below())) ? cost + 8 : cost;
	}

	static boolean isLava(BlockState state) {
		return state.getFluidState().is(FluidTags.LAVA);
	}

	/** Blocks that hurt, trap or take the player somewhere else. */
	private static boolean isDanger(BlockState state) {
		if (state.isAir()) return false;
		return isLava(state) || state.is(BlockTags.FIRE) || state.is(BlockTags.PORTALS) || isHot(state) || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.POWDER_SNOW)
				|| state.is(Blocks.COBWEB) || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.BUBBLE_COLUMN);
	}

	private static boolean isHot(BlockState state) {
		return state.is(Blocks.MAGMA_BLOCK) || state.getBlock() instanceof CampfireBlock && state.getValue(BlockStateProperties.LIT);
	}
}
