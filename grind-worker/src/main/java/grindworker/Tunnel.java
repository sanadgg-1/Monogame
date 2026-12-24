package grindworker;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Digs a tunnel one wide and two high where the player looks, and takes the ores that it uncovers. */
public final class Tunnel extends Job {
	private static final int DARK = 1;
	private static final int TORCHES_APART = 5;
	private static final int STUCK_TICKS = 60;
	/** From here the next blocks are in reach. */
	private static final double CLOSE_ENOUGH = 1.1;
	private static final int SETTLE_TICKS = 15;
	private static final int MOST_WAIT_TICKS = 400;

	private final int length;
	private Direction way;
	/** The last block of the tunnel that is done. */
	private BlockPos at;
	private BlockPos start;
	private int dug;
	private int mined;
	private int lastTorch = -TORCHES_APART;
	private boolean torchTried;
	private int stuck;
	/** How long no block fell, counting down. */
	private int quiet;
	private int waited;
	private final Deque<BlockPos> uncovered = new ArrayDeque<>();
	private final Set<BlockPos> looked = new HashSet<>();
	private Pickup pickup;
	private Goal goal;
	/** Whether the player has arrived in the last block that is done. */
	private boolean here = true;
	private boolean tookOres;

	/** @param length in blocks */
	public Tunnel(int length) {
		this.length = length;
	}

	@Override
	public String name() {
		return "Tunnel";
	}

	@Override
	public String progress() {
		return dug + " of " + count(length, "block", "blocks") + ", " + count(mined, "ore", "ores");
	}

	/** Where it began, to find the way back, or null. */
	public BlockPos start() {
		return start;
	}

	@Override
	protected String begin() {
		way = player().getDirection();
		start = at = feet();
		pickup = new Pickup(walker, hands);
		uncover();
		return hands.toolFor(Blocks.STONE.defaultBlockState()) < 0 ? "you need a pickaxe that is not about to break" : null;
	}

	private static boolean isOre(BlockState state) {
		return state.is(BlockTags.ORES) || state.is(Blocks.NETHER_QUARTZ_ORE) || state.is(Blocks.ANCIENT_DEBRIS) || state.is(Blocks.RAW_IRON_BLOCK) || state.is(Blocks.RAW_COPPER_BLOCK) || state.is(Blocks.RAW_GOLD_BLOCK);
	}

	private static boolean isRock(BlockState state) {
		return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER) || state.is(BlockTags.DIRT) || isOre(state);
	}

	@Override
	protected void tick() {
		if (hands.freeSlots() == 0) {
			finish("your bag is full");
			return;
		}
		Walker.State walk = here ? Walker.State.THERE : walker.go(goal);
		here = walk == Walker.State.THERE;
		if (walk == Walker.State.STUCK) {
			finish("the way is blocked at " + where(at));
			return;
		}
		// Ores and torches wait until the player stands still. Digging goes on while they walk up.
		if (!here && (!uncovered.isEmpty() || dug >= length || Math.hypot(at.getX() + 0.5 - player().getX(), at.getZ() + 0.5 - player().getZ()) > CLOSE_ENOUGH || isDarkHere())) {
			body.look(Vec3.atCenterOf(at.relative(way).above()));
			return;
		}
		if (here && (mineOres() || light())) return;
		if (dug >= length) {
			finish("");
			return;
		}
		dig();
	}

	private void finish(String why) {
		done(progress() + (why.isEmpty() ? "" : ", " + why));
	}

	// Ores

	/** Remembers what the player sees from here for the first time. */
	private void uncover() {
		for (BlockPos pos : List.of(at, at.above())) lookAround(pos);
	}

	private void lookAround(BlockPos open) {
		for (Direction side : Direction.values()) {
			BlockPos pos = open.relative(side);
			if (looked.add(pos) && isOre(state(pos))) uncovered.add(pos);
		}
	}

	private boolean mineOres() {
		if (!config.ores) return false;
		if (!uncovered.isEmpty()) {
			BlockPos ore = uncovered.peek();
			// What the player stands on waits until the next block, and holes in the floor stay shallow.
			boolean underFeet = ore.equals(at.below());
			if (underFeet && uncovered.size() == 1) return false;
			if (underFeet) {
				uncovered.add(uncovered.poll());
				return true;
			}
			BlockHitResult first = Sight.first(player().getEyePosition(), ore);
			// A vein behind the edge of its own hole takes a block more, unless there is water or lava behind it.
			boolean skip = ore.getY() < at.getY() - 1 || first == null || first.getBlockPos().getY() < at.getY() && !first.getBlockPos().equals(ore) || fluidBeside(ore) != null || fluidBeside(first.getBlockPos()) != null || !hands.canMine(state(ore));
			Miner.State result = skip ? Miner.State.HIDDEN : miner.mine(ore, Tunnel::isRock);
			if (result == Miner.State.MINING) return true;
			uncovered.poll();
			if (result == Miner.State.DONE) {
				mined++;
				tookOres = true;
				pickup.expect();
				lookAround(ore);
			}
			return true;
		}
		// The stone lies in the way and comes along by itself.
		if (tookOres) tookOres = pickup.collect(at, 3, stack -> !Tower.isSpare(stack));
		return tookOres;
	}

	// Torches

	private boolean isDarkHere() {
		return config.torches && !torchTried && dug - lastTorch >= TORCHES_APART && dug > 0 && client.level.getBrightness(LightLayer.BLOCK, at) <= DARK && hands.has(stack -> stack.is(Items.TORCH));
	}

	private boolean light() {
		if (!isDarkHere()) return false;
		BlockPos behind = at.relative(way.getOpposite());
		BlockPos spot = behind.above();
		if (!state(spot).isAir()) {
			torchTried = true;
			return false;
		}
		switch (placer.place(spot, stack -> stack.is(Items.TORCH), state -> state.is(Blocks.WALL_TORCH) || state.is(Blocks.TORCH))) {
			case PLACING -> {
				return true;
			}
			case DONE -> lastTorch = dug;
			case NO_ITEM, CANT -> torchTried = true;
		}
		return false;
	}

	// Digging

	/** Lava or water next to a block, or null. */
	private String fluidBeside(BlockPos pos) {
		for (Direction side : Direction.values()) {
			BlockState state = state(pos.relative(side));
			if (Terrain.isLava(state)) return "lava";
			if (!state.getFluidState().isEmpty()) return "water";
		}
		return Terrain.isLava(state(pos)) ? "lava" : state(pos).getFluidState().isEmpty() ? null : "water";
	}

	private static String where(BlockPos pos) {
		return pos.getX() + " " + pos.getY() + " " + pos.getZ();
	}

	private void dig() {
		BlockPos ahead = at.relative(way);
		for (BlockPos pos : List.of(ahead.above(), ahead)) {
			String fluid = fluidBeside(pos);
			if (fluid != null) {
				if (here) finish("then " + fluid + " is next to the way at " + where(pos));
				return;
			}
		}
		for (BlockPos pos : List.of(ahead.above(), ahead)) {
			BlockState state = state(pos);
			if (state.getCollisionShape(client.level, pos).isEmpty() && !state.is(Blocks.COBWEB)) continue;
			if (state.hasBlockEntity()) {
				finish("then there is " + state.getBlock().getName().getString() + " in the way at " + where(pos));
				return;
			}
			if (state.getBlock() instanceof FallingBlock) quiet = SETTLE_TICKS;
			switch (miner.mine(pos, there -> !there.hasBlockEntity())) {
				case MINING, DONE -> stuck = 0;
				case NO_TOOL -> finish("no pickaxe is left that is not about to break");
				case REFUSED -> finish("the block at " + where(pos) + " can't be broken");
				case HIDDEN -> {
					walker.center(at, 0.2);
					if (++stuck > STUCK_TICKS) finish("I can't reach the block at " + where(pos));
				}
			}
			return;
		}
		if (isFalling(ahead)) return;
		Terrain.Cell next = new Terrain(client.level).at(ahead);
		if (next.kind() != Terrain.Kind.STAND) {
			bridge(ahead.below());
			return;
		}
		at = ahead;
		goal = Goal.near(at, 0);
		here = false;
		dug++;
		stuck = waited = 0;
		torchTried = false;
		uncover();
		walker.go(goal);
	}

	/** Sand and gravel come down before the player walks on. The client hears of each block a little late. */
	private boolean isFalling(BlockPos ahead) {
		boolean loose = state(ahead.above(2)).getBlock() instanceof FallingBlock && (quiet > 0 || state(ahead.above()).isAir()) && Sight.see(player().getEyePosition(), ahead.above(2)) != null;
		if (loose || !client.level.getEntitiesOfClass(FallingBlockEntity.class, new AABB(ahead).expandTowards(0, 12, 0)).isEmpty()) quiet = Math.max(quiet, SETTLE_TICKS);
		return quiet > 0 && --quiet > 0 && ++waited < MOST_WAIT_TICKS;
	}

	/** Fills a small hole in the floor. */
	private void bridge(BlockPos floor) {
		switch (placer.place(floor, Tower::isSpare, state -> state.isCollisionShapeFullBlock(client.level, floor))) {
			case PLACING, DONE -> stuck = 0;
			case NO_ITEM, CANT -> {
				if (++stuck > 5) finish("then there is a hole at " + where(floor));
			}
		}
	}
}
