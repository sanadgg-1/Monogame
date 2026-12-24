package grindworker;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** One thing the worker does until it is done. */
public abstract class Job {
	protected final Minecraft client = Minecraft.getInstance();
	Worker worker;
	Config config;
	Body body;
	Hands hands;
	Clicks clicks;
	Walker walker;
	Miner miner;
	Placer placer;
	Clicker clicker;
	Chests chests;
	Tower tower;
	/** Whether {@link #begin} has run. */
	boolean started;

	/** What the job is called, such as "Tunnel". */
	public abstract String name();

	/** How far it is, such as "34 of 100 blocks". */
	public abstract String progress();

	/** Checks what it needs. @return why it can't start, or null */
	protected String begin() {
		return null;
	}

	/** Called every game tick until the job calls {@link #done} or {@link #fail}. */
	protected abstract void tick();

	/** Called once when it is over, also when the player stopped it. */
	protected void end() {}

	/** False in the middle of something, such as a jump. Then eating has to wait. */
	protected boolean canPause() {
		return true;
	}

	protected final void done(String result) {
		worker.finished(this, result, true);
	}

	protected final void fail(String reason) {
		worker.finished(this, reason, false);
	}

	protected final LocalPlayer player() {
		return client.player;
	}

	protected final BlockPos feet() {
		return Terrain.feet(player().getX(), player().getY(), player().getZ());
	}

	protected final BlockState state(BlockPos pos) {
		return client.level.getBlockState(pos);
	}

	static String count(int count, String one, String many) {
		return count + " " + (count == 1 ? one : many);
	}
}
