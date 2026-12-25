package gsetrunner;

import grindworker.Approach;
import grindworker.Clicker;
import grindworker.Goal;
import java.util.UUID;
import kittracker.KitTracker;
import kittracker.Trader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.npc.villager.Villager;

/** Walks up to a villager and opens its trades. */
final class Visit extends Opened {
	static final String SLEEPS = " sleeps";
	static final String NO_STICKS = "Stick Trader makes no sticks out of the wood in the bag";

	private static final int NEAR = 4;
	/** So long the server gets to show who is there. */
	private static final int LOOK_TICKS = 40;
	/** Making sticks of a full bag takes a few seconds. */
	private static final int STICK_TICKS = 20 * 12;
	/** So long it is in sight but can't be clicked, before the player takes another place. */
	private static final int CLICK_TICKS = 60;

	private final UUID id;
	private final BlockPos lastSeen;
	private final String who;
	private final String doing;
	/** It is only opened with at least this many sticks. */
	private final int sticks;
	private int waited;
	private Goal goal;
	private Approach approach;
	private Villager approached;
	private int clicking;
	private int looked;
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
		return villager() != null && approach != null && approached == villager() && approach.isThere();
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
		if (villager.isSleeping()) {
			fail(who + SLEEPS);
			return false;
		}
		if (approached != villager) {
			// It is another object after it was out of sight.
			approached = villager;
			approach = approach(villager);
			goal = null;
			walker.reset();
		}
		switch (approach.go()) {
			case COMING -> clicking = 0;
			case CUT_OFF -> fail("I can't get to " + who);
			case HIDDEN -> {
				String what = approach.inTheWay();
				fail("I can't click " + who + " from anywhere I can walk to" + (what.isEmpty() ? ", they are too far away from there" : ". In the way: " + what));
			}
			case THERE -> {
				if (Goods.carriedSticks() < sticks) {
					if (++waited > STICK_TICKS) fail(NO_STICKS);
					return false;
				}
				if (clicker.click(villager) == Clicker.State.CLICKED) {
					clicking = 0;
					clickedAt = System.currentTimeMillis();
					return true;
				}
				if (++clicking > CLICK_TICKS) {
					clicking = 0;
					approach.refuse();
				}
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
