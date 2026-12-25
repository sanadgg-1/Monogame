package gsetrunner;

import grindworker.Job;
import grindworker.Pulse;
import kitautopilot.Autopilot;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/** Opens something and leaves the rest to Stick Trader and Kit Autopilot, until they are done with it. Or does something there itself. */
abstract class Opened extends Job {
	/** What comes next in what is open. */
	enum Act {
		/** It is still at it. */
		BUSY,
		/** It has to be closed and opened again. */
		AGAIN,
		/** Nothing is left to do here. */
		DONE
	}

	private static final int OPEN_TICKS = 40;
	private static final int OFFER_TICKS = 60;
	/** So long nothing may happen before it counts as done. */
	private static final int QUIET_OPEN = 12;
	private static final int QUIET_CLOSED = 6;
	private static final int TRIES = 3;
	/** Stick Trader first makes sticks of the logs. */
	private static final int MOST_CRAFTING_TICKS = 100;
	/** Longer than a brewing stand or a furnace takes for one step. */
	private static final int MOST_STILL_TICKS = 20 * 30;

	private int clickedFor;
	private int tries;
	private boolean opened;
	private int openFor;
	private int quiet;
	/** Ticks in which nothing changed, whatever the other mods say. */
	private int still;
	private int waited;
	private long last;
	/** Whether the click came from here, so that what is open belongs to this. */
	private boolean clicked;
	/** So long the server gets to notice that it is closed. */
	private int pause;
	private int cutShort;

	/** Walks there and clicks it once. @return whether it clicked */
	abstract boolean click();

	/** Whether it has been open since the last click, even if it is closed again. */
	boolean wasOpen() {
		return false;
	}

	/** Whether {@link #act} does the work, and no other mod. */
	boolean actsItself() {
		return false;
	}

	/** Does something in what is open, called every tick. */
	Act act() {
		return Act.DONE;
	}

	/** What the player reads when it does not open. */
	abstract String closed();

	/** Called when the other mods are done. */
	abstract void finish();

	@Override
	protected boolean usesScreens() {
		return clicked;
	}

	static boolean isStickTraderBusy() {
		return Boolean.TRUE.equals(StickTraderLink.get("busy"));
	}

	private boolean isOpen() {
		return player().containerMenu != player().inventoryMenu;
	}

	/** The server needs a moment for every answer. */
	final int ping() {
		PlayerInfo info = client.getConnection().getPlayerInfo(player().getUUID());
		return info == null ? 0 : Math.min(40, info.getLatency() / 50 + 1);
	}

	@Override
	protected void tick() {
		// Nothing comes of it as long as the server hangs, and that says nothing about this.
		if (clicked && Pulse.isStalled()) return;
		if (pause > 0) {
			pause--;
			return;
		}
		if (!opened) {
			if (clicked && isOpen()) {
				opened = true;
				openFor = quiet = 0;
				return;
			}
			// Stick Trader can be done and gone within the same tick.
			if (clicked && wasOpen()) {
				opened = true;
				openFor = quiet = 0;
				return;
			}
			if (clicked) {
				if (++clickedFor <= OPEN_TICKS + ping()) return;
				clicked = false;
				if (++tries >= TRIES) fail(closed());
				return;
			}
			if (isOpen()) return;
			if ((isStickTraderBusy() || Autopilot.isWorking()) && ++waited < MOST_CRAFTING_TICKS && isThere()) return;
			if (click()) {
				clicked = true;
				clickedFor = 0;
			}
			return;
		}
		openFor++;
		if (actsItself()) {
			actItself();
			return;
		}
		long now = fingerprint();
		still = now == last ? still + 1 : 0;
		quiet = still == 0 || isStickTraderBusy() && still < MOST_CRAFTING_TICKS || Autopilot.isWorking() && still < MOST_STILL_TICKS ? 0 : quiet + 1;
		last = now;
		if (isOpen()) {
			if (player().containerMenu instanceof MerchantMenu menu && menu.getOffers().isEmpty() && openFor < OFFER_TICKS) return;
			if (quiet < QUIET_OPEN + ping()) return;
			player().closeContainer();
			quiet = 0;
		} else if (quiet >= QUIET_CLOSED + ping()) {
			finish();
		}
	}

	private void actItself() {
		if (!isOpen()) {
			// The server closed it, or the villager went out of reach.
			if (++cutShort >= TRIES) finish();
			else again();
			return;
		}
		if (player().containerMenu instanceof MerchantMenu menu && menu.getOffers().isEmpty() && openFor < OFFER_TICKS) return;
		switch (act()) {
			case BUSY -> {}
			case AGAIN -> {
				player().closeContainer();
				again();
			}
			case DONE -> {
				player().closeContainer();
				finish();
			}
		}
	}

	private void again() {
		opened = clicked = false;
		tries = 0;
		pause = 1;
	}

	/** Whether the player stands where it can be clicked. */
	abstract boolean isThere();

	/** Changes with everything that is moved, traded or paid. */
	private long fingerprint() {
		long sum = player().experienceLevel;
		AbstractContainerMenu menu = player().containerMenu;
		sum = sum * 31 + menu.containerId;
		for (int i = 0; i < menu.slots.size(); i++) {
			ItemStack stack = menu.getSlot(i).getItem();
			sum = sum * 31 + (stack.isEmpty() ? 0 : stack.getItem().hashCode() * 127L + stack.getCount());
		}
		if (menu instanceof MerchantMenu merchant) for (MerchantOffer offer : merchant.getOffers()) sum = sum * 31 + offer.getUses();
		return sum;
	}

	@Override
	protected void end() {
		if (clicked && isOpen()) player().closeContainer();
	}
}
