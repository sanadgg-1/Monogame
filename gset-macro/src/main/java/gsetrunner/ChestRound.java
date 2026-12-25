package gsetrunner;

import grindworker.Approach;
import grindworker.Chests;
import grindworker.Job;
import grindworker.Sight;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/** Goes from chest to chest and does something in each. */
abstract class ChestRound extends Job {
	private static final double IN_SIGHT = 48;

	final Deque<BlockPos> chestsLeft = new ArrayDeque<>();
	private Approach approach;
	/** Whether everything in the open chest is clicked and the server's answer is on its way. */
	private boolean acted;
	private int closing;
	/** Why the last chest did not work out, or empty. */
	String problem = "";

	ChestRound(Collection<BlockPos> chests) {
		chestsLeft.addAll(chests);
	}

	/** Whether nothing is left to do, so the other chests do not matter. */
	abstract boolean isEnough();

	/** Clicks in the open chest, called until it returns true. */
	abstract boolean act();

	/** The server has answered, so what is in the open chest and the bag is what is really there. */
	void acted(BlockPos chest) {}

	/** Called when no chest is left or needed. */
	abstract void finish();

	@Override
	protected void tick() {
		if (closing > 0) {
			// Lets other mods see that it is closed before the next one opens.
			closing--;
			return;
		}
		if (chestsLeft.isEmpty() || !chests.isBusy() && isEnough()) {
			finish();
			return;
		}
		BlockPos chest = chestsLeft.peek();
		if (!chests.isBusy()) {
			if (chest.closerToCenterThan(player().position(), IN_SIGHT) && client.level.isLoaded(chest) && !Chests.isChest(state(chest))) {
				next("the chest at " + chest.toShortString() + " is gone");
				return;
			}
			if (approach == null) approach = approach(otherHalf(chest) == null ? new BlockPos[] {chest} : new BlockPos[] {chest, otherHalf(chest)});
			switch (approach.go()) {
				case COMING -> {
					return;
				}
				case CUT_OFF, HIDDEN -> {
					next("I can't get to the chest at " + chest.toShortString());
					return;
				}
				case THERE -> {}
			}
			BlockPos seen = inReach(chest);
			// The eyes are lower for a moment after sneaking.
			if (seen == null) return;
			// Another mod still has something open.
			if (player().containerMenu != player().inventoryMenu) return;
			opening = seen;
		}
		switch (chests.open(opening)) {
			case OPENING -> {}
			case FAILED -> next("the chest at " + chest.toShortString() + " does not open");
			case OPEN -> {
				if (acted) {
					acted(chest);
					next("");
				} else if (act()) {
					acted = true;
					clicks.sync();
				}
			}
		}
	}

	private BlockPos opening;

	private void next(String problem) {
		if (!problem.isEmpty()) this.problem = problem;
		chests.close();
		chestsLeft.poll();
		approach = null;
		acted = false;
		walker.reset();
		closing = 2;
	}

	/** The half of the chest that can be clicked from here, or null. */
	private BlockPos inReach(BlockPos chest) {
		if (Sight.see(player().getEyePosition(), chest) != null) return chest;
		BlockPos other = otherHalf(chest);
		return other != null && Sight.see(player().getEyePosition(), other) != null ? other : null;
	}

	private BlockPos otherHalf(BlockPos chest) {
		BlockState state = state(chest);
		if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return null;
		Direction side = ChestBlock.getConnectedDirection(state);
		return chest.relative(side);
	}
}
