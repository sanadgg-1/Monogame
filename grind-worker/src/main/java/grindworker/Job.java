package grindworker;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;

/** One thing the worker does until it is done. Bigger jobs are made of others with {@link #work}. */
public abstract class Job {
	/** How a part of a job went. */
	public record Outcome(boolean good, String result) {}

	protected final Minecraft client = Minecraft.getInstance();
	Worker worker;
	protected Config config;
	protected Body body;
	protected Hands hands;
	protected Clicks clicks;
	protected Walker walker;
	protected Miner miner;
	protected Placer placer;
	protected Clicker clicker;
	protected Chests chests;
	Tower tower;
	/** Whether {@link #begin} has run. */
	boolean started;
	/** The job it is a part of, or null. */
	private Job whole;
	/** What it does at the moment as a part of itself, or null. */
	private Job part;
	private Outcome outcome;

	/** What the job is called, such as "Tunnel". */
	public abstract String name();

	/** What stands in front of its lines in the chat. */
	protected String sender() {
		return "Grind Worker";
	}

	/** Whether the line above the hotbar says how far it is. A job with a panel of its own does not need it. */
	protected boolean showsStatus() {
		return true;
	}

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
		return part == null || part.canPause();
	}

	/** Whether the open trades or workstation belong to the job. Otherwise it waits until the player closes them. */
	protected boolean usesScreens() {
		return part != null && part.usesScreens();
	}

	/** Whether something may hurt the player a little, such as in a mob farm. Low health still ends the work. */
	protected boolean expectsDamage() {
		return part != null && part.expectsDamage();
	}

	protected final void done(String result) {
		over(result, true);
	}

	protected final void fail(String reason) {
		over(reason, false);
	}

	private void over(String result, boolean good) {
		if (whole == null) worker.finished(this, result, good);
		else outcome = new Outcome(good, result);
	}

	/** Does another job as a part of this one. Call every tick with the same job. @return how it went, or null while it is at it */
	protected final Outcome work(Job next) {
		if (part != next) {
			drop();
			part = next;
			part.whole = this;
			part.outcome = null;
			part.started = false;
			part.equip(this);
		}
		if (!part.started) {
			part.started = true;
			String problem = part.begin();
			if (problem != null && part.outcome == null) part.fail(problem);
		} else {
			part.tick();
		}
		Outcome result = part.outcome;
		if (result != null) drop();
		return result;
	}

	/** Lets go of the part it is doing, if any. */
	protected final void drop() {
		if (part == null) return;
		Job last = part;
		part = null;
		last.endAll();
		worker.letGo();
	}

	/** Ends it and what it is doing. */
	final void endAll() {
		if (part != null) {
			Job last = part;
			part = null;
			last.endAll();
		}
		if (started) end();
	}

	private void equip(Job from) {
		equip(from.worker, from.config, from.body, from.hands, from.clicks, from.walker, from.miner, from.placer, from.clicker, from.chests, from.tower);
	}

	final void equip(Worker worker, Config config, Body body, Hands hands, Clicks clicks, Walker walker, Miner miner, Placer placer, Clicker clicker, Chests chests, Tower tower) {
		this.worker = worker;
		this.config = config;
		this.body = body;
		this.hands = hands;
		this.clicks = clicks;
		this.walker = walker;
		this.miner = miner;
		this.placer = placer;
		this.clicker = clicker;
		this.chests = chests;
		this.tower = tower;
	}

	private Job outermost() {
		return whole == null ? this : whole.outermost();
	}

	/** Gets the player to where they can click this villager or other entity. */
	protected final Approach approach(Entity entity) {
		return new Approach(walker, body, entity);
	}

	/** Gets the player to where they can click this entity and this block without another step. */
	protected final Approach approach(Entity entity, BlockPos block) {
		return new Approach(walker, body, entity, block);
	}

	/** Gets the player to where they can click one of these blocks. */
	protected final Approach approach(BlockPos... blocks) {
		return new Approach(walker, body, blocks);
	}

	/** Writes a line in the player's chat. */
	protected final void tell(String message) {
		worker.tell(outermost(), message);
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

	protected static String count(int count, String one, String many) {
		return count + " " + (count == 1 ? one : many);
	}
}
