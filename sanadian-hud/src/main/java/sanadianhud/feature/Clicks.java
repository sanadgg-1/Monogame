package sanadianhud.feature;

import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

/** Clicks in the open container for the player, a few in each tick and never so many that a server minds. */
final class Clicks {
	/** Does one click and returns true, or returns false when nothing is left to do. */
	interface Job {
		boolean step();
	}

	/** Servers often allow 500 packets in 7 seconds. */
	private static final double MOST_AT_ONCE = 150;
	private static final double PER_TICK = 1.25;

	private final Minecraft client = Minecraft.getInstance();
	private double left = MOST_AT_ONCE;
	private Job job;
	private AbstractContainerMenu menu;

	boolean busy() {
		return job != null;
	}

	void start(Job job) {
		if (busy()) return;
		this.job = job;
		menu = client.player.containerMenu;
	}

	void tick(int most) {
		left = Math.min(MOST_AT_ONCE, left + PER_TICK);
		if (client.player == null || client.player.containerMenu != menu) job = null;
		for (int i = 0; i < most && job != null && left >= 1; i++) {
			left--;
			if (!job.step()) job = null;
		}
	}

	void click(Slot slot, int button, ContainerInput input) {
		client.gameMode.handleContainerInput(menu.containerId, slot.index, button, input, client.player);
	}
}
