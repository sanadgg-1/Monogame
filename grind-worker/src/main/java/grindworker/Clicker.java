package grindworker;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Right-clicks blocks, such as chests, repeaters or soil. */
final class Clicker {
	enum State { TURNING, CLICKED, HIDDEN }

	private final Minecraft client = Minecraft.getInstance();
	private final Body body;

	Clicker(Body body) {
		this.body = body;
	}

	/** Looks at the block and clicks it once. */
	State click(BlockPos pos) {
		return click(pos, null);
	}

	/** @param side the side to click, or null for any */
	State click(BlockPos pos, Direction side) {
		LocalPlayer player = client.player;
		BlockHitResult seen = side == null ? Sight.see(player.getEyePosition(), pos) : see(player.getEyePosition(), pos, side);
		if (seen == null) return State.HIDDEN;
		body.look(seen.getLocation());
		BlockHitResult hit = Sight.crosshair();
		if (body.steadyFor() < 1 || hit == null || !hit.getBlockPos().equals(pos) || side != null && hit.getDirection() != side || player.isShiftKeyDown()) return State.TURNING;
		Walker.use(client, hit);
		return State.CLICKED;
	}

	static BlockHitResult see(Vec3 eyes, BlockPos pos, Direction side) {
		for (Vec3 spot : Sight.spots(eyes, pos, side)) {
			BlockHitResult hit = Sight.toward(eyes, spot);
			if (hit != null && hit.getBlockPos().equals(pos) && hit.getDirection() == side) return hit;
		}
		return null;
	}
}
