package grindworker;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Moves the player for a job the way keys and mouse do. Every tick a job says what it wants, and the game's own
 * movement code does it in the next one. The view really turns to what is mined, clicked or walked to.
 */
public final class Body {
	private static final float FASTEST_TURN = 55;
	private static final float SLOWEST_TURN = 9;
	private static final float TURN_PART = 0.45F;
	/** Close enough to count as standing still. */
	private static final float STEADY = 0.6F;
	private static final float WALKING_PITCH = 12;

	private final Minecraft client = Minecraft.getInstance();
	private boolean active;
	private float fromYaw;
	private float fromPitch;
	private float toYaw;
	private float toPitch;
	private int steadyFor;

	private Vec3 looking;
	private boolean moving;
	private double moveX;
	private double moveZ;
	private boolean jumping;
	private boolean sneaking;
	private boolean sprinting;
	private boolean mining;

	/** Forgets what the job wanted in the last tick. */
	void begin() {
		if (!active) {
			active = true;
			fromYaw = toYaw = client.player.getYRot();
			fromPitch = toPitch = client.player.getXRot();
		}
		looking = null;
		moving = jumping = sneaking = sprinting = mining = false;
	}

	/** Leaves the view and the keys to somebody else for this tick. */
	void letGo() {
		active = false;
	}

	/** Works out how far the view turns until the next tick. */
	void finish() {
		if (!active) return;
		fromYaw = toYaw;
		fromPitch = toPitch;
		float yaw = toYaw;
		float pitch = toPitch;
		if (looking != null) {
			Vec3 eyes = client.player.getEyePosition();
			// Straight up or down any direction will do.
			if (Math.abs(looking.x - eyes.x) > 0.01 || Math.abs(looking.z - eyes.z) > 0.01) yaw = Stance.yaw(eyes, looking);
			pitch = Stance.pitch(eyes, looking);
		} else if (moving) {
			yaw = moveYaw();
			pitch = WALKING_PITCH;
		}
		float turnYaw = Mth.wrapDegrees(yaw - toYaw);
		float turnPitch = pitch - toPitch;
		float turn = Math.max(Math.abs(turnYaw), Math.abs(turnPitch));
		float most = Math.clamp(turn * TURN_PART + SLOWEST_TURN, SLOWEST_TURN, FASTEST_TURN);
		float part = turn <= most ? 1 : most / turn;
		toYaw += turnYaw * part;
		toPitch = Math.clamp(toPitch + turnPitch * part, -90, 90);
		steadyFor = turn <= STEADY ? steadyFor + 1 : 0;
	}

	void stop() {
		active = false;
		looking = null;
		moving = jumping = sneaking = sprinting = mining = false;
	}

	/** For how many ticks the view has been still. The server knows it after one. */
	public int steadyFor() {
		return steadyFor;
	}

	public void turnFrame() {
		if (active && client.player != null) turn(client.getDeltaTracker().getGameTimeDeltaPartialTick(false));
	}

	/** Finishes the turn, so the server gets the right direction. */
	void turnTick() {
		if (active && client.player != null) turn(1);
	}

	private void turn(float part) {
		client.player.setYRot(fromYaw + (toYaw - fromYaw) * part);
		client.player.setXRot(Math.clamp(fromPitch + (toPitch - fromPitch) * part, -90, 90));
	}

	// What jobs ask for

	public void look(Vec3 target) {
		looking = target;
	}

	/** Goes in a direction. The view turns there too, unless the job looks at something else. */
	public void move(double x, double z) {
		moving = true;
		moveX = x;
		moveZ = z;
	}

	public void jump() {
		jumping = true;
	}

	public void sneak() {
		sneaking = true;
	}

	public void sprint() {
		sprinting = true;
	}

	/** Keeps the block breaking that the job works on. */
	public void mine() {
		mining = true;
	}

	public boolean isMining() {
		return active && mining;
	}

	private float moveYaw() {
		return (float) (Mth.atan2(moveZ, moveX) * Mth.RAD_TO_DEG) - 90;
	}

	/** Presses the keys that lead closest to where the job wants to go. */
	void steer(ClientInput input, boolean sprintHeld) {
		LocalPlayer player = client.player;
		int side = moving ? Math.floorMod(Math.round(Mth.wrapDegrees(moveYaw() - player.getYRot()) / 45), 8) : -1;
		boolean forward = side == 0 || side == 1 || side == 7;
		boolean right = side >= 1 && side <= 3;
		boolean back = side >= 3 && side <= 5;
		boolean left = side >= 5 && side <= 7;
		input.keyPresses = new Input(forward, back, left, right, jumping, sneaking, sprinting || sprintHeld);
		input.moveVector = new Vec2(left ? 1 : right ? -1 : 0, forward ? 1 : back ? -1 : 0).normalized();
	}
}
