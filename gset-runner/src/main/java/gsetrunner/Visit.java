package gsetrunner;

import grindworker.Clicker;
import grindworker.Goal;
import grindworker.Sight;
import grindworker.Walker;
import java.util.UUID;
import kittracker.KitTracker;
import kittracker.Trader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.npc.villager.Villager;

/** Walks up to a villager and opens its trades. */
final class Visit extends Opened {
	static final String SLEEPS = " sleeps";
	static final String NO_STICKS = "Stick Trader makes no sticks out of the wood in the bag";

	private static final int MOST_WALKS = 3;
	private static final int NEAR = 4;
	/** So long the server gets to show who is there. */
	private static final int LOOK_TICKS = 40;
	/** Making sticks of a full bag takes a few seconds. */
	private static final int STICK_TICKS = 20 * 12;

	private final UUID id;
	private final BlockPos lastSeen;
	private final String who;
	private final String doing;
	/** It is only opened with at least this many sticks. */
	private final int sticks;
	private int waited;
	private Goal goal;
	private int walks;
	private int looked;
	private boolean found;
	private long clickedAt;

	/**
	 * @param lastSeen where it was the last time
	 * @param who such as "the librarian at 10, 64, -20"
	 * @param doing such as "sells sticks"
	 * @param sticks how many it takes for one trade, or 0 to trade something else
	 */
	Visit(UUID id, BlockPos lastSeen, String who, String doing, int sticks) {
		this.id = id;
		this.lastSeen = lastSeen;
		this.who = who;
		this.doing = doing;
		this.sticks = sticks;
	}

	@Override
	public String name() {
		return "Visit";
	}

	@Override
	public String progress() {
		return doing;
	}

	private Villager villager() {
		return client.level.getEntity(id) instanceof Villager villager && villager.isAlive() ? villager : null;
	}

	@Override
	boolean isThere() {
		Villager villager = villager();
		return villager != null && Sight.see(player().getEyePosition(), villager) != null;
	}

	@Override
	boolean click() {
		Villager villager = villager();
		if (villager == null) {
			if (goal == null) goal = Goal.near(lastSeen, NEAR);
			switch (walker.go(goal)) {
				case WALKING -> {}
				case STUCK -> fail("I can't get to " + who);
				case THERE -> {
					if (++looked > LOOK_TICKS) fail(who + " is gone");
				}
			}
			return false;
		}
		if (!found) {
			found = true;
			goal = null;
			walker.reset();
		}
		if (villager.isSleeping()) {
			fail(who + SLEEPS);
			return false;
		}
		if (isThere()) {
			walker.reset();
			if (Goods.carriedSticks() < sticks) {
				if (++waited > STICK_TICKS) fail(NO_STICKS);
				return false;
			}
			if (clicker.click(villager) != Clicker.State.CLICKED) return false;
			clickedAt = System.currentTimeMillis();
			return true;
		}
		if (goal == null) goal = Goal.reach(villager);
		switch (walker.go(goal)) {
			case WALKING -> {}
			case STUCK -> fail("I can't get to " + who + " within normal reach");
			case THERE -> {
				// It moved, or looks different from here than expected.
				goal = null;
				walker.reset();
				if (++walks >= MOST_WALKS) fail("I can't click " + who + " from anywhere near it");
			}
		}
		return false;
	}

	/** Kit Tracker writes down every villager that opens. */
	@Override
	boolean wasOpen() {
		Trader trader = KitTracker.tracker().traders().get(id);
		return trader != null && trader.seen >= clickedAt;
	}

	@Override
	String closed() {
		return who + " does not open its trades";
	}

	@Override
	void finish() {
		done("visited " + who);
	}
}
