package grindworker;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Breaks blocks as a player does: look at it, take the right tool, hold until it is gone. */
public final class Miner {
	public enum State {
		MINING, DONE,
		/** Out of reach or behind something that has to stay. */
		HIDDEN,
		/** No tool left that gets it. */
		NO_TOOL,
		/** The server puts it back, or it can't be broken. */
		REFUSED
	}

	private static final int CAME_BACK_TICKS = 100;
	private static final int MOST_REFUSALS = 3;
	private static final int SPARE_TICKS = 80;
	/** So long it may take until the crosshair is on the block. */
	private static final int MOST_AIMING_TICKS = 100;

	private record Broken(long at, int refusals) {}

	private final Minecraft client = Minecraft.getInstance();
	private final Body body;
	private final Hands hands;
	private final Map<BlockPos, Broken> broken = new HashMap<>();
	private long ticks;
	private BlockPos target;
	private long started;
	private double expected;
	private int aiming;

	Miner(Body body, Hands hands) {
		this.body = body;
		this.hands = hands;
	}

	void tick() {
		ticks++;
		if (ticks % 200 == 0) broken.values().removeIf(old -> old.refusals() < MOST_REFUSALS && ticks - old.at() > CAME_BACK_TICKS * 4);
	}

	void reset() {
		broken.clear();
		target = null;
		aiming = 0;
	}

	static boolean isGone(BlockState state) {
		return state.isAir() || !state.getFluidState().isEmpty() && state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock;
	}

	public boolean isRefused(BlockPos pos) {
		return broken.containsKey(pos) && broken.get(pos).refusals() >= MOST_REFUSALS;
	}

	/** The player put a new block there, so it did not come back by itself. */
	void expectNew(BlockPos pos) {
		broken.remove(pos);
	}

	/** Call every tick until it is no longer mining. */
	public State mine(BlockPos pos) {
		return mine(pos, state -> false);
	}

	/** @param inTheWay what may be broken too if it hides the block */
	public State mine(BlockPos pos, Predicate<BlockState> inTheWay) {
		LocalPlayer player = client.player;
		BlockState state = player.level().getBlockState(pos);
		if (isGone(state)) return State.DONE;
		if (isRefused(pos) || state.getDestroySpeed(player.level(), pos) < 0) return State.REFUSED;
		BlockHitResult seen = Sight.first(player.getEyePosition(), pos);
		if (seen == null) return State.HIDDEN;
		BlockPos at = seen.getBlockPos();
		if (!at.equals(pos)) {
			state = player.level().getBlockState(at);
			if (!inTheWay.test(state) || isRefused(at) || state.getDestroySpeed(player.level(), at) < 0) return State.HIDDEN;
		}
		if (!hands.canMine(state)) return State.NO_TOOL;
		if (!at.equals(target)) {
			target = at;
			started = ticks;
			expected = 0;
			Broken before = broken.get(at);
			if (before != null && ticks - before.at() < CAME_BACK_TICKS && !(state.getBlock() instanceof FallingBlock)) {
				broken.put(at, new Broken(ticks, before.refusals() + 1));
				if (before.refusals() + 1 >= MOST_REFUSALS) return State.REFUSED;
			}
		}
		body.look(seen.getLocation());
		body.mine();
		int tool = hands.toolFor(state);
		if (tool >= 0 && !hands.hold(tool)) return State.MINING;
		BlockHitResult hit = Sight.crosshair();
		if (hit == null || !hit.getBlockPos().equals(at)) {
			if (++aiming <= MOST_AIMING_TICKS) return State.MINING;
			aiming = 0;
			broken.put(at, new Broken(ticks, MOST_REFUSALS));
			return State.REFUSED;
		}
		aiming = 0;
		if (expected == 0) {
			started = ticks;
			expected = 1 / Math.max(1e-5, state.getDestroyProgress(player, player.level(), at));
		}
		if (ticks - started > expected * 3 + SPARE_TICKS) {
			broken.put(at, new Broken(ticks, MOST_REFUSALS));
			return State.REFUSED;
		}
		if (client.gameMode.continueDestroyBlock(at, hit.getDirection())) {
			player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
			player.connection.send(ServerboundPunchPacket.INSTANCE);
		}
		if (isGone(player.level().getBlockState(at))) {
			Broken before = broken.get(at);
			broken.put(at, new Broken(ticks, before == null ? 0 : before.refusals()));
			target = null;
		}
		return isGone(player.level().getBlockState(pos)) ? State.DONE : State.MINING;
	}
}
