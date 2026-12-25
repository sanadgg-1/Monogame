package grindworker;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Walks to a place. */
public final class GoTo extends Job {
	private static final double NEAR = 1.5;
	private static final double REACH = 4;

	private final String place;
	private final BlockPos target;
	private final boolean anyHeight;
	private final boolean reach;
	private Goal goal;

	/** @param place what the player calls it */
	public GoTo(String place, BlockPos target) {
		this(place, target, false, false);
	}

	private GoTo(String place, BlockPos target, boolean anyHeight, boolean reach) {
		this.place = place;
		this.target = target;
		this.anyHeight = anyHeight;
		this.reach = reach;
	}

	/** To the surface above or below a spot. */
	public static GoTo surface(String place, int x, int z) {
		return new GoTo(place, new BlockPos(x, 0, z), true, false);
	}

	/** To where a block such as a chest can be used. */
	public static GoTo reach(String place, BlockPos block) {
		return new GoTo(place, block, false, true);
	}

	@Override
	public String name() {
		return "Go to " + place;
	}

	@Override
	public String progress() {
		return (int) away() + " blocks left";
	}

	private double away() {
		double dx = target.getX() + 0.5 - player().getX();
		double dz = target.getZ() + 0.5 - player().getZ();
		return Math.sqrt(dx * dx + dz * dz + (anyHeight ? 0 : Math.pow(target.getY() - player().getY(), 2)));
	}

	@Override
	protected String begin() {
		if (reach) goal = Goal.where(target, REACH, this::sees);
		else if (!anyHeight) goal = Goal.near(target, NEAR);
		else goal = new Goal() {
			@Override
			public Area area() {
				if (!client.level.hasChunkAt(target)) return new Area(target, NEAR, null, true);
				return new Area(target.atY(client.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, target.getX(), target.getZ())), NEAR, null);
			}

			@Override
			public boolean reached(BlockPos feet) {
				return left(feet) <= 0 && feet.getY() >= client.level.getHeight(Heightmap.Types.MOTION_BLOCKING, feet.getX(), feet.getZ()) - 1;
			}

			@Override
			public double left(BlockPos feet) {
				return Math.max(0, Math.hypot(feet.getX() - target.getX(), feet.getZ() - target.getZ()) - NEAR);
			}
		};
		return null;
	}

	private boolean sees(BlockPos feet) {
		return !feet.equals(target) && Sight.see(new Vec3(feet.getX() + 0.5, feet.getY() + player().getEyeHeight(), feet.getZ() + 0.5), target) != null;
	}

	@Override
	protected void tick() {
		switch (walker.go(goal)) {
			case THERE -> done("you are at " + place);
			case STUCK -> fail("I can't find a safe way further, " + progress());
			case WALKING -> {}
		}
	}
}
