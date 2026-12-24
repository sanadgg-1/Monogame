package grindworker;

import java.util.Set;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Compares a block with the one a schematic wants. Only what the builder decides counts, not what the neighbors do to it. */
final class Likeness {
	/** What it takes to get from the block that is there to the wanted one. */
	enum Step { NOTHING, PLACE, ADD, CLICK, POT, HOE, SHOVEL, WRONG }

	/** Set by how the block is placed. */
	private static final Set<Property<?>> PLACED = Set.of(BlockStateProperties.FACING, BlockStateProperties.FACING_HOPPER, BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.AXIS, BlockStateProperties.HORIZONTAL_AXIS,
			BlockStateProperties.HALF, BlockStateProperties.ATTACH_FACE, BlockStateProperties.ROTATION_16, BlockStateProperties.ORIENTATION, BlockStateProperties.HANGING, BlockStateProperties.VERTICAL_DIRECTION,
			BlockStateProperties.DOOR_HINGE);
	/** Goes up when more of the same is added. */
	private static final Set<IntegerProperty> COUNTS = Set.of(BlockStateProperties.LAYERS, BlockStateProperties.CANDLES, BlockStateProperties.PICKLES, BlockStateProperties.EGGS, BlockStateProperties.FLOWER_AMOUNT, BlockStateProperties.SEGMENT_AMOUNT);
	/** Changes with a right-click. */
	private static final Set<Property<?>> CLICKED = Set.of(BlockStateProperties.DELAY, BlockStateProperties.MODE_COMPARATOR, BlockStateProperties.INVERTED, BlockStateProperties.NOTE);
	private static final Set<Property<?>> SIDES = Set.of(BlockStateProperties.UP, BlockStateProperties.DOWN, BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST);

	private Likeness() {}

	/** Whether this is a part that comes with another block, or nothing to place at all. */
	static boolean isSkipped(BlockState wanted) {
		return wanted.isAir() || wanted.getBlock() instanceof LiquidBlock || wanted.is(Blocks.PISTON_HEAD) || wanted.is(Blocks.MOVING_PISTON) || wanted.is(Blocks.STRUCTURE_VOID) || wanted.is(Blocks.LIGHT)
				|| wanted.getValueOrElse(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER) == DoubleBlockHalf.UPPER || wanted.getValueOrElse(BlockStateProperties.BED_PART, BedPart.FOOT) == BedPart.HEAD;
	}

	/** The item that begins this block, or air when there is none. */
	static Item item(BlockState wanted) {
		if (wanted.getBlock() instanceof FlowerPotBlock) return Items.FLOWER_POT;
		return wanted.is(Blocks.FARMLAND) || wanted.is(Blocks.DIRT_PATH) ? Items.DIRT : wanted.getBlock().asItem();
	}

	/** How many of the item go into it. */
	static int amount(BlockState wanted) {
		for (IntegerProperty property : COUNTS) if (wanted.hasProperty(property)) return wanted.getValue(property);
		return isDouble(wanted) ? 2 : 1;
	}

	private static boolean isDouble(BlockState state) {
		return state.hasProperty(BlockStateProperties.SLAB_TYPE) && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE;
	}

	/** Grass grows on dirt by itself. */
	private static boolean isSame(Block is, BlockState wanted) {
		return wanted.is(is) || wanted.is(Blocks.GRASS_BLOCK) && is == Blocks.DIRT;
	}

	private static boolean opensByHand(BlockState state) {
		return state.getBlock() instanceof FenceGateBlock || DoorBlock.isWoodenDoor(state) || state.getBlock() instanceof TrapDoorBlock && !state.is(Blocks.IRON_TRAPDOOR);
	}

	private static boolean isClicked(Property<?> property, BlockState wanted) {
		return CLICKED.contains(property) || property == BlockStateProperties.OPEN && opensByHand(wanted);
	}

	private static boolean hasSides(BlockState state) {
		return state.getBlock() instanceof MultifaceBlock || state.getBlock() instanceof VineBlock;
	}

	static Step next(BlockState is, BlockState wanted) {
		if (!isSame(is.getBlock(), wanted)) {
			if (wanted.getBlock() instanceof FlowerPotBlock && is.is(Blocks.FLOWER_POT)) return Step.POT;
			if (is.is(Blocks.DIRT) || is.is(Blocks.GRASS_BLOCK)) {
				if (wanted.is(Blocks.FARMLAND)) return Step.HOE;
				if (wanted.is(Blocks.DIRT_PATH)) return Step.SHOVEL;
			}
			return is.canBeReplaced() ? Step.PLACE : Step.WRONG;
		}
		if (!wanted.is(is.getBlock())) return Step.NOTHING;
		boolean add = false;
		boolean click = false;
		for (Property<?> property : wanted.getProperties()) {
			if (is.getValue(property).equals(wanted.getValue(property))) continue;
			if (PLACED.contains(property)) return Step.WRONG;
			if (property instanceof IntegerProperty count && COUNTS.contains(count)) {
				if (is.getValue(count) > wanted.getValue(count)) return Step.WRONG;
				add = true;
			} else if (property == BlockStateProperties.SLAB_TYPE) {
				if (!isDouble(wanted)) return Step.WRONG;
				add = true;
			} else if (isClicked(property, wanted)) {
				click = true;
			} else if (hasSides(wanted) && SIDES.contains(property)) {
				if (is.getValue(property).equals(true)) return Step.WRONG;
				add = true;
			}
		}
		return add ? Step.ADD : click ? Step.CLICK : Step.NOTHING;
	}

	/** Whether placing this brings it closer to what is wanted. */
	static boolean isGood(BlockState result, BlockState is, BlockState wanted, boolean partnerIsThere) {
		if (!isSame(result.getBlock(), wanted) && !(wanted.getBlock() instanceof FlowerPotBlock && result.is(Blocks.FLOWER_POT)) && !(result.is(Blocks.DIRT) && item(wanted) == Items.DIRT)) return false;
		if (!wanted.is(result.getBlock())) return true;
		boolean more = !is.is(result.getBlock());
		for (Property<?> property : wanted.getProperties()) {
			if (property instanceof IntegerProperty count && COUNTS.contains(count)) {
				if (result.getValue(count) > wanted.getValue(count)) return false;
				more |= is.hasProperty(count) && result.getValue(count) > is.getValue(count);
			} else if (property == BlockStateProperties.SLAB_TYPE && isDouble(wanted)) {
				more |= isDouble(result);
			} else if (property == BlockStateProperties.CHEST_TYPE) {
				ChestType type = result.getValue(BlockStateProperties.CHEST_TYPE);
				if (type != wanted.getValue(BlockStateProperties.CHEST_TYPE) && (partnerIsThere || type != ChestType.SINGLE)) return false;
			} else if (hasSides(wanted) && SIDES.contains(property)) {
				if (result.getValue(property).equals(true) && wanted.getValue(property).equals(false)) return false;
				more |= is.hasProperty(property) && result.getValue(property).equals(true) && is.getValue(property).equals(false);
			} else if ((PLACED.contains(property) || property == BlockStateProperties.SLAB_TYPE) && !result.getValue(property).equals(wanted.getValue(property))) {
				return false;
			}
		}
		return more && (!(wanted.getBlock() instanceof BaseRailBlock rail) || runsAlong(result.getValue(rail.getShapeProperty()), wanted.getValue(rail.getShapeProperty())));
	}

	/** Rails bend by themselves, but a straight one has to point the right way. */
	private static boolean runsAlong(RailShape is, RailShape wanted) {
		boolean eastWest = wanted == RailShape.EAST_WEST || wanted == RailShape.ASCENDING_EAST || wanted == RailShape.ASCENDING_WEST;
		boolean northSouth = wanted == RailShape.NORTH_SOUTH || wanted == RailShape.ASCENDING_NORTH || wanted == RailShape.ASCENDING_SOUTH;
		return !eastWest && !northSouth || eastWest != (is == RailShape.NORTH_SOUTH || is == RailShape.ASCENDING_NORTH || is == RailShape.ASCENDING_SOUTH);
	}
}
