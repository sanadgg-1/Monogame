package kitautopilot;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import kittracker.plan.Method;
import kittracker.plan.Planner.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Keeps blocks that take a while busy, such as brewing stands. Opening one starts it. From then on it
 * visits every one within reach when it is done, takes things out and puts new ones in.
 */
abstract class Rounds {
	/** The server may run a little behind. */
	static final int SPARE_TICKS = 5;
	private static final int OPEN_TIMEOUT = 60;
	private static final double WALKED_OFF = 32;

	static final class Station {
		/** When to look again, or never until something changes. */
		long readyAt;
		boolean busy;
	}

	final Config config;
	final Clicks clicks;
	final Map<BlockPos, Station> stations = new HashMap<>();
	/** The open station's menu, or null. */
	AbstractContainerMenu menu;
	long ticks;
	int finished;
	/** Why there is nothing left to do here, or empty. */
	String problem = "";
	private final String name;
	private final String noun;
	private final String working;
	private final String made;
	private boolean active;
	private BlockPos clicked;
	private boolean sneaking;
	private AbstractContainerMenu leftOpen;
	private BlockPos opening;
	private int openingFor;

	/**
	 * @param noun what a station is called
	 * @param working what it does, such as "brewing"
	 * @param made what comes out, such as "potions"
	 */
	Rounds(Config config, Clicks clicks, String name, String noun, String working, String made) {
		this.config = config;
		this.clicks = clicks;
		this.name = name;
		this.noun = noun;
		this.working = working;
		this.made = made;
	}

	abstract boolean isOn();

	abstract boolean handles(AbstractContainerMenu menu);

	abstract Predicate<BlockState> block();

	abstract Method.Kind kind();

	/** How long the open station needs until it is done, or 0 when it does nothing. */
	abstract int ticksLeft();

	/** Takes out what is done and starts the next. Sets the station busy if it does. @return whether anything changed */
	abstract boolean work(Station station, List<Step> steps);

	boolean isActive() {
		return active;
	}

	/** Whether it goes round, or has not looked at the open one yet. */
	boolean isWorking(LocalPlayer player) {
		return active || handles(player.containerMenu) && player.containerMenu != leftOpen;
	}

	void clicked(BlockPos pos, boolean sneaking) {
		clicked = pos;
		this.sneaking = sneaking;
	}

	void stop() {
		active = false;
		stations.clear();
		menu = null;
		leftOpen = null;
		opening = null;
		finished = 0;
	}

	private void stop(String message) {
		String done = finished + " " + made + " done";
		KitAutopilot.say(name, finished == 0 ? message.isEmpty() ? "done" : message : message.isEmpty() ? done : done + ", " + message);
		stop();
	}

	void tick(Minecraft client, LocalPlayer player) {
		ticks++;
		if (handles(player.containerMenu)) {
			AbstractContainerMenu open = player.containerMenu;
			if (open == leftOpen) return;
			if (open != menu) {
				menu = open;
				opening = null;
				if (!isOn() || sneaking || clicked == null) leftOpen = open;
				// Also brings the time left, which the server sends last.
				else clicks.sync();
			} else if (clicks.ready()) {
				visit(player);
			}
			return;
		}
		menu = null;
		if (!active) return;
		if (player.isShiftKeyDown()) {
			stop("stopped");
			return;
		}
		if (stations.keySet().stream().noneMatch(pos -> pos.closerToCenterThan(player.position(), WALKED_OFF))) {
			stop("stopped, you walked away");
			return;
		}
		if (player.containerMenu != player.inventoryMenu || client.gui.screen() != null) return;
		if (opening != null) {
			if (++openingFor > OPEN_TIMEOUT) {
				stations.remove(opening);
				opening = null;
			}
			return;
		}
		next();
	}

	/** Opens a station that is due, or says how long the others take. */
	private void next() {
		if (stations.values().stream().noneMatch(station -> station.busy || station.readyAt <= ticks)) {
			stop(problem);
			return;
		}
		for (Map.Entry<BlockPos, Station> entry : stations.entrySet()) {
			if (entry.getValue().readyAt > ticks) continue;
			BlockHitResult hit = Stations.look(entry.getKey());
			if (hit == null) continue;
			opening = entry.getKey();
			openingFor = 0;
			Stations.use(hit);
			clicks.spend();
			return;
		}
		if (ticks % 20 != 0) return;
		long due = stations.values().stream().filter(station -> station.readyAt <= ticks).count();
		long busy = stations.values().stream().filter(station -> station.busy).count();
		long soonest = stations.values().stream().filter(station -> station.busy).mapToLong(station -> station.readyAt).min().orElse(ticks);
		if (due > 0) KitAutopilot.say(name, due + " " + noun + (due == 1 ? " is" : "s are") + " ready, come back to go on");
		else KitAutopilot.say(name, busy + " " + noun + (busy == 1 ? " " : "s ") + working + ", next in " + (soonest - ticks + 19) / 20 + " s. Sneak to stop");
	}

	private void visit(LocalPlayer player) {
		Station station = stations.computeIfAbsent(clicked, any -> new Station());
		station.busy = false;
		station.readyAt = Long.MAX_VALUE;
		KitAutopilot.tracker().refresh();
		List<Step> steps = KitAutopilot.tracker().plan().steps().stream().filter(step -> step.method().kind() == kind() && step.missing() > 0).toList();
		boolean did = false;
		problem = "";
		if (!active) Stations.inReach(block()).forEach(hit -> stations.computeIfAbsent(hit.getBlockPos(), any -> new Station()));
		if (ticksLeft() > 0) {
			waitFor(station, ticksLeft());
			did = active || !steps.isEmpty();
		} else if (active || !steps.isEmpty()) {
			did = work(station, steps);
		}

		if (!did && !active) {
			// Nothing to do, so this is an ordinary visit.
			if (!steps.isEmpty() && !problem.isEmpty()) KitAutopilot.say(name, problem);
			stations.clear();
			leftOpen = menu;
			return;
		}
		active = true;
		player.closeContainer();
	}

	void waitFor(Station station, int time) {
		station.busy = true;
		station.readyAt = ticks + time + SPARE_TICKS;
	}

	/** What was taken out can keep other stations busy. */
	void checkOthersAgain() {
		stations.values().stream().filter(other -> !other.busy).forEach(other -> other.readyAt = ticks);
	}

	/** Shift-clicks something out of the station. False when there is no room for it. */
	boolean takeOut(Slot slot) {
		clicks.move(slot);
		if (!slot.hasItem()) return true;
		problem = "your inventory is full";
		return false;
	}
}
