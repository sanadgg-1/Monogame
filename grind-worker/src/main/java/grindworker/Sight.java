package grindworker;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** What the player can see and reach. Jobs only touch what is under the crosshair. */
final class Sight {
	/** Spots on the side of a block, from its middle outwards. None is exactly in the middle, where slabs, stairs and doors change over. */
	private static final double[][] SPOTS = {{0.47, 0.53}, {0.47, 0.25}, {0.53, 0.75}, {0.25, 0.47}, {0.75, 0.53}, {0.15, 0.15}, {0.85, 0.15}, {0.15, 0.85}, {0.85, 0.85}, {0.04, 0.47}, {0.96, 0.53}, {0.47, 0.04}, {0.53, 0.96}};
	/** Stays clear of the very end of the player's reach. */
	private static final double SPARE_REACH = 0.05;

	private Sight() {}

	static double reach() {
		return Minecraft.getInstance().player.blockInteractionRange() - SPARE_REACH;
	}

	/** The block in the middle of the screen, or null. */
	static BlockHitResult crosshair() {
		LocalPlayer player = Minecraft.getInstance().player;
		Vec3 eyes = player.getEyePosition();
		return clip(eyes, eyes.add(player.getViewVector(1).scale(player.blockInteractionRange())));
	}

	private static BlockHitResult clip(Vec3 eyes, Vec3 end) {
		LocalPlayer player = Minecraft.getInstance().player;
		BlockHitResult hit = player.level().clip(new ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.BLOCK ? hit : null;
	}

	/** What the player would hit when looking at this point, or null when that is nothing or too far away. */
	static BlockHitResult toward(Vec3 eyes, Vec3 point) {
		Vec3 way = point.subtract(eyes);
		double reach = reach();
		if (way.lengthSqr() > (reach + 0.5) * (reach + 0.5)) return null;
		BlockHitResult hit = clip(eyes, eyes.add(way.normalize().scale(reach)));
		return hit;
	}

	/** Points on one side of a block, or none when that side faces away. */
	static List<Vec3> spots(Vec3 eyes, BlockPos pos, Direction side) {
		VoxelShape shape = Minecraft.getInstance().level.getBlockState(pos).getShape(Minecraft.getInstance().level, pos);
		if (shape.isEmpty()) return List.of();
		AABB box = shape.bounds().move(pos);
		double plane = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(side.getAxis()) : box.min(side.getAxis());
		double distance = (eyes.get(side.getAxis()) - plane) * side.getAxisDirection().getStep();
		if (distance <= 0 || distance > reach()) return List.of();
		List<Vec3> spots = new ArrayList<>(SPOTS.length);
		for (double[] spot : SPOTS) {
			spots.add(switch (side.getAxis()) {
				case X -> new Vec3(plane, lerp(box.minY, box.maxY, spot[1]), lerp(box.minZ, box.maxZ, spot[0]));
				case Y -> new Vec3(lerp(box.minX, box.maxX, spot[0]), plane, lerp(box.minZ, box.maxZ, spot[1]));
				case Z -> new Vec3(lerp(box.minX, box.maxX, spot[0]), lerp(box.minY, box.maxY, spot[1]), plane);
			});
		}
		return spots;
	}

	private static double lerp(double from, double to, double part) {
		return from + (to - from) * part;
	}

	/** Where the player sees this block, or null if it is out of reach or behind something. */
	static BlockHitResult see(Vec3 eyes, BlockPos pos) {
		if (new AABB(pos).distanceToSqr(eyes) > reach() * reach()) return null;
		for (int spot = 0; spot < SPOTS.length; spot++) {
			for (Direction side : Direction.values()) {
				List<Vec3> spots = spots(eyes, pos, side);
				if (spots.isEmpty()) continue;
				BlockHitResult hit = toward(eyes, spots.get(spot));
				if (hit != null && hit.getBlockPos().equals(pos)) return hit;
			}
		}
		return null;
	}

	/** The first block in the way of this one, itself if nothing is, or null when it is too far away. */
	static BlockHitResult first(Vec3 eyes, BlockPos pos) {
		BlockHitResult seen = see(eyes, pos);
		if (seen != null) return seen;
		BlockHitResult hit = toward(eyes, Vec3.atCenterOf(pos));
		return hit != null && Vec3.atCenterOf(pos).distanceTo(eyes) <= reach() + 0.4 ? hit : null;
	}
}
