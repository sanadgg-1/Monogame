package grindworker;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** What the player can see and reach. Jobs only touch what is under the crosshair. */
public final class Sight {
	/** Spots on the side of a block, from its middle outwards. None is exactly in the middle, where slabs, stairs and doors change over. */
	private static final double[][] SPOTS = {{0.47, 0.53}, {0.47, 0.25}, {0.53, 0.75}, {0.25, 0.47}, {0.75, 0.53}, {0.15, 0.15}, {0.85, 0.15}, {0.15, 0.85}, {0.85, 0.85}, {0.04, 0.47}, {0.96, 0.53}, {0.47, 0.04}, {0.53, 0.96}};
	/** Stays clear of the very end of the player's reach. */
	private static final double SPARE_REACH = 0.05;

	private Sight() {}

	static double reach() {
		return Minecraft.getInstance().player.blockInteractionRange() - SPARE_REACH;
	}

	/** The block in the middle of the screen, or null. */
	public static BlockHitResult crosshair() {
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
	public static BlockHitResult see(Vec3 eyes, BlockPos pos) {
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

	// Entities

	/** Spots on the box of an entity, its face first. */
	private static final double[] HEIGHTS = {0.85, 0.65, 0.4, 0.95, 0.15, 0.75, 0.55, 0.25};
	private static final double[][] SIDES = {{0.5, 0.5}, {0.15, 0.5}, {0.85, 0.5}, {0.5, 0.15}, {0.5, 0.85}, {0.1, 0.1}, {0.9, 0.1}, {0.1, 0.9}, {0.9, 0.9}};

	static double entityReach() {
		return Minecraft.getInstance().player.entityInteractionRange() - SPARE_REACH;
	}

	/** Where the player could click this entity, or null if it is too far away or behind something. */
	public static Vec3 see(Vec3 eyes, Entity entity) {
		AABB box = entity.getBoundingBox();
		if (box.distanceToSqr(eyes) > entityReach() * entityReach()) return null;
		for (double height : HEIGHTS) {
			for (double[] side : SIDES) {
				Vec3 spot = new Vec3(lerp(box.minX, box.maxX, side[0]), lerp(box.minY, box.maxY, height), lerp(box.minZ, box.maxZ, side[1]));
				if (isFirst(eyes, spot, entity)) return spot;
			}
		}
		// At the very end of the reach only the nearest edge will do.
		Vec3 nearest = nearest(eyes, box);
		return isFirst(eyes, nearest, entity) ? nearest : null;
	}

	private static Vec3 nearest(Vec3 eyes, AABB box) {
		AABB inside = box.deflate(0.02);
		return new Vec3(Math.clamp(eyes.x, inside.minX, inside.maxX), Math.clamp(eyes.y, inside.minY, inside.maxY), Math.clamp(eyes.z, inside.minZ, inside.maxZ));
	}

	private static boolean isFirst(Vec3 eyes, Vec3 spot, Entity entity) {
		return entity(eyes, eyes.add(spot.subtract(eyes).normalize().scale(entityReach()))) == entity;
	}

	/** What the player would hit instead of this entity, such as "Oak Trapdoor", or an empty string. */
	static String inTheWay(Vec3 eyes, Entity entity) {
		AABB box = entity.getBoundingBox();
		Vec3 face = new Vec3(box.getCenter().x, lerp(box.minY, box.maxY, HEIGHTS[0]), box.getCenter().z);
		BlockHitResult block = clip(eyes, face);
		Vec3 last = block == null ? face : block.getLocation();
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(Minecraft.getInstance().player, eyes, last, new AABB(eyes, last).inflate(1), EntitySelector.CAN_BE_PICKED, eyes.distanceToSqr(last));
		if (hit != null && hit.getEntity() != entity) return hit.getEntity().getName().getString();
		return block == null ? "" : Minecraft.getInstance().level.getBlockState(block.getBlockPos()).getBlock().getName().getString();
	}

	/** The entity in the middle of the screen, or null. */
	public static Entity crosshairEntity() {
		LocalPlayer player = Minecraft.getInstance().player;
		Vec3 eyes = player.getEyePosition();
		return entity(eyes, eyes.add(player.getViewVector(1).scale(player.entityInteractionRange())));
	}

	/** The first thing that can be clicked on this line, or null when a block comes first. */
	private static Entity entity(Vec3 eyes, Vec3 end) {
		LocalPlayer player = Minecraft.getInstance().player;
		BlockHitResult block = clip(eyes, end);
		Vec3 last = block == null ? end : block.getLocation();
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eyes, last, new AABB(eyes, last).inflate(1), EntitySelector.CAN_BE_PICKED, eyes.distanceToSqr(last));
		return hit == null ? null : hit.getEntity();
	}

	/** The first block in the way of this one, itself if nothing is, or null when it is too far away. */
	static BlockHitResult first(Vec3 eyes, BlockPos pos) {
		BlockHitResult seen = see(eyes, pos);
		if (seen != null) return seen;
		BlockHitResult hit = toward(eyes, Vec3.atCenterOf(pos));
		return hit != null && Vec3.atCenterOf(pos).distanceTo(eyes) <= reach() + 0.4 ? hit : null;
	}
}
