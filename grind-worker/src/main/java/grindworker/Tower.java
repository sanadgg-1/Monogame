package grindworker;

import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Climbs on blocks placed under the feet, and digs down again. */
final class Tower {
	enum State { WORKING, DONE, FAILED }

	private static final int MOST_TICKS = 100;
	private static final double CENTERED = 0.15;
	private static final Set<Item> SPARE = Set.of(Items.DIRT, Items.COARSE_DIRT, Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.NETHERRACK, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.TUFF,
			Items.BLACKSTONE, Items.END_STONE);

	private final Minecraft client = Minecraft.getInstance();
	private final Body body;
	private final Hands hands;
	private final Walker walker;
	private final Miner miner;
	/** Where the feet were when the current step began, or null between steps. */
	private BlockPos from;
	private int ticks;

	Tower(Body body, Hands hands, Walker walker, Miner miner) {
		this.body = body;
		this.hands = hands;
		this.walker = walker;
		this.miner = miner;
	}

	void reset() {
		from = null;
	}

	/** Whether the player is in the air because of a step. */
	boolean isBusy() {
		return from != null;
	}

	/** Blocks that nobody misses. */
	static boolean isSpare(ItemStack stack) {
		return SPARE.contains(stack.getItem());
	}

	/** Blocks to climb on: the player has to break them again on the way down. */
	boolean isClimbable(ItemStack stack) {
		return isSpare(stack) && hands.canMine(Block.byItem(stack.getItem()).defaultBlockState());
	}

	private boolean begin() {
		LocalPlayer player = client.player;
		if (from == null) {
			if (!player.onGround()) return false;
			from = Terrain.feet(player.getX(), player.getY(), player.getZ());
			ticks = 0;
		}
		return true;
	}

	private State end(State state) {
		from = null;
		return state;
	}

	/** One block higher. @param inTheWay what may be broken above the head and at the feet */
	State up(Predicate<ItemStack> block, Predicate<BlockState> inTheWay) {
		LocalPlayer player = client.player;
		if (!begin()) return State.WORKING;
		if (player.onGround() && player.getY() > from.getY() + 0.9) {
			// Otherwise it looks as if the server had put back what was mined there before.
			miner.expectNew(from);
			return end(State.DONE);
		}
		if (++ticks > MOST_TICKS) return end(State.FAILED);
		BlockPos ceiling = from.above(2);
		if (player.onGround() && !client.level.getBlockState(ceiling).getCollisionShape(client.level, ceiling).isEmpty()) {
			if (!inTheWay.test(client.level.getBlockState(ceiling))) return end(State.FAILED);
			ticks = 0;
			Miner.State mining = miner.mine(ceiling, inTheWay);
			return switch (mining) {
				case MINING, DONE -> State.WORKING;
				default -> end(State.FAILED);
			};
		}
		if (player.onGround() && !walker.center(from, CENTERED)) return State.WORKING;
		BlockState below = client.level.getBlockState(from);
		// Nothing can be put where a flower or a sapling stands.
		if (player.onGround() && !below.isAir() && !below.canBeReplaced() && inTheWay.test(below)) {
			return switch (miner.mine(from, inTheWay)) {
				case MINING, DONE -> State.WORKING;
				default -> end(State.FAILED);
			};
		}
		body.look(new Vec3(player.getX(), player.getY() - 1, player.getZ()));
		int index = hands.find(block);
		if (index < 0) return end(State.FAILED);
		if (!hands.hold(index) || player.getXRot() < 85) return State.WORKING;
		if (below.isAir() || below.canBeReplaced()) {
			body.jump();
			BlockHitResult hit = Sight.crosshair();
			if (player.getY() >= from.getY() + 1.02 && hit != null && (hit.getBlockPos().equals(from.below()) && hit.getDirection() == Direction.UP || hit.getBlockPos().equals(from))) Walker.use(client, hit);
		}
		return State.WORKING;
	}

	/** One block lower, unless that would be a fall. */
	State down() {
		LocalPlayer player = client.player;
		if (!begin()) return State.WORKING;
		if (player.onGround() && player.getY() < from.getY() - 0.9) return end(State.DONE);
		if (++ticks > MOST_TICKS * 2) return end(State.FAILED);
		if (!player.onGround()) return State.WORKING;
		if (!walker.center(from, CENTERED)) return State.WORKING;
		if (!isSafeBelow(from.below())) return end(State.FAILED);
		return switch (miner.mine(from.below())) {
			case MINING, DONE -> State.WORKING;
			default -> end(State.FAILED);
		};
	}

	/** Whether something to land on follows within a few blocks. */
	boolean isSafeBelow(BlockPos floor) {
		for (int down = 1; down <= 3; down++) {
			BlockPos pos = floor.below(down);
			BlockState state = client.level.getBlockState(pos);
			if (Terrain.isLava(state)) return false;
			if (!state.getCollisionShape(client.level, pos).isEmpty()) return true;
		}
		return false;
	}
}
