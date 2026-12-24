package grindworker;

import java.util.function.Supplier;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

/** A way to stand somewhere: where the player is now, or where they could go. */
record Stance(Vec3 feet, Vec3 eyes, boolean sneaking) {
	private static final double EYES = 1.62;
	private static final double EYES_SNEAKING = 1.27;

	static Stance now(LocalPlayer player) {
		return new Stance(player.position(), player.getEyePosition(), player.isShiftKeyDown());
	}

	static Stance on(BlockPos pos, double floor) {
		Vec3 feet = new Vec3(pos.getX() + 0.5, floor, pos.getZ() + 0.5);
		return new Stance(feet, feet.add(0, EYES, 0), false);
	}

	/** The same place, sneaking or not. */
	Stance sneaking(boolean sneak) {
		return sneak == sneaking ? this : new Stance(feet, eyes.add(0, sneak ? EYES_SNEAKING - EYES : EYES - EYES_SNEAKING, 0), sneak);
	}

	/** Runs something as if the player stood here and looked there, so the game itself says what would happen. */
	<T> T pretend(LocalPlayer player, Vec3 target, Supplier<T> action) {
		Vec3 position = player.position();
		float yaw = player.getYRot();
		float pitch = player.getXRot();
		Input keys = player.input.keyPresses;
		try {
			if (!position.equals(feet)) player.setPos(feet);
			player.setYRot(yaw(eyes, target));
			player.setXRot(pitch(eyes, target));
			player.input.keyPresses = new Input(false, false, false, false, false, sneaking, false);
			return action.get();
		} finally {
			player.input.keyPresses = keys;
			player.setXRot(pitch);
			player.setYRot(yaw);
			if (!position.equals(feet)) player.setPos(position);
		}
	}

	static float yaw(Vec3 eyes, Vec3 target) {
		return (float) (Mth.atan2(target.z - eyes.z, target.x - eyes.x) * Mth.RAD_TO_DEG) - 90;
	}

	static float pitch(Vec3 eyes, Vec3 target) {
		double dx = target.x - eyes.x;
		double dz = target.z - eyes.z;
		return (float) -(Mth.atan2(target.y - eyes.y, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
	}
}
