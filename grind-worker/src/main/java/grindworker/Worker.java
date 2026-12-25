package grindworker;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;

/** Does one job after the other, and stops as soon as something is wrong. */
public final class Worker {
	private static final int SHORT = 70;
	private static final int STATUS_TICKS = 10;

	private final Minecraft client = Minecraft.getInstance();
	private final Config config;
	private final Body body = new Body();
	private final Clicks clicks;
	private final Hands hands;
	private final Miner miner;
	private final Placer placer;
	private final Clicker clicker;
	private final Walker walker;
	private final Chests chests;
	private final Tower tower;
	private final Eater eater;

	private final Deque<Job> waiting = new ArrayDeque<>();
	private Job job;
	private int ticks;
	private float health;
	/** Players who were already here when the work began. */
	private final Set<UUID> known = new HashSet<>();
	/** Keys that were down already. They count once they are pressed again. */
	private Input held = Input.EMPTY;
	private String lastResult = "";

	Worker(Config config) {
		this.config = config;
		clicks = new Clicks(config);
		hands = new Hands(config, clicks);
		miner = new Miner(body, hands);
		placer = new Placer(body, hands, miner);
		clicker = new Clicker(body);
		walker = new Walker(config, body);
		chests = new Chests(clicker, clicks);
		tower = new Tower(body, hands, walker, miner);
		eater = new Eater(hands);
	}

	// For the screen and for other mods

	/** Does these jobs one after the other. What it was doing ends. @return why it can't, or null */
	public String start(List<Job> jobs) {
		LocalPlayer player = client.player;
		if (player == null || jobs.isEmpty()) return "Join a world first.";
		if (!GrindWorker.isOn()) return "Grind Worker is off on this server.";
		if (player.isSpectator() || player.isPassenger() || !player.isAlive()) return "Stand on your own feet first.";
		if (player.getHealth() < config.minHealth) return "You are hurt. Heal up first.";
		stop(null);
		waiting.addAll(jobs);
		health = player.getHealth();
		held = player.input.keyPresses;
		known.clear();
		nearbyPlayers().forEach(other -> known.add(other.getUUID()));
		hands.begin();
		miner.reset();
		next();
		return null;
	}

	/** Ends the work. @param why what the player reads, or null for nothing */
	public void stop(String why) {
		if (job == null) return;
		Job last = job;
		waiting.clear();
		String progress = last.started ? last.progress() : "";
		over();
		if (why == null) return;
		lastResult = last.name() + " stopped" + (why.isEmpty() ? "" : ", " + why) + (progress.isEmpty() ? "" : ". " + capital(progress));
		tell(last, lastResult);
	}

	public boolean isBusy() {
		return job != null;
	}

	/** What it does now, or empty. */
	public String status() {
		return job == null ? "" : job.started ? job.name() + ": " + job.progress() : job.name();
	}

	/** What the last job said when it was over. */
	public String lastResult() {
		return lastResult;
	}

	public List<Job> jobs() {
		List<Job> jobs = new ArrayList<>();
		if (job != null) jobs.add(job);
		jobs.addAll(waiting);
		return jobs;
	}

	// For the game's hooks

	public Body body() {
		return body;
	}

	public boolean isEating() {
		return eater.isEating();
	}

	/** Gets the keys the player really holds, and presses the ones the job needs. */
	public void steer(ClientInput input) {
		if (job == null) return;
		Input keys = input.keyPresses;
		if (moves(keys)) stop("you moved");
		else body.steer(input, keys.sprint());
	}

	/** Whether the player presses a key to walk that was not down before. */
	private boolean moves(Input keys) {
		held = new Input(held.forward() && keys.forward(), held.backward() && keys.backward(), held.left() && keys.left(), held.right() && keys.right(), held.jump() && keys.jump(), held.shift() && keys.shift(), false);
		return keys.forward() && !held.forward() || keys.backward() && !held.backward() || keys.left() && !held.left() || keys.right() && !held.right() || keys.jump() && !held.jump() || keys.shift() && !held.shift();
	}

	/** What the player holds down, also while Baritone has replaced the game's own keys. */
	private Input keys() {
		Options options = client.options;
		return new Input(options.keyUp.isDown(), options.keyDown.isDown(), options.keyLeft.isDown(), options.keyRight.isDown(), options.keyJump.isDown(), options.keyShift.isDown(), options.keySprint.isDown());
	}

	// Working

	private void next() {
		over();
		job = waiting.poll();
		if (job == null) return;
		job.equip(this, config, body, hands, clicks, walker, miner, placer, clicker, chests, tower);
	}

	/** Lets go of everything the last job used. */
	private void over() {
		boolean wasLast = job != null && waiting.isEmpty();
		if (job != null) job.endAll();
		job = null;
		eater.stop();
		letGo();
		body.stop();
		if (wasLast) hands.tidy();
	}

	/** Forgets what the last job or part of one was about to do. */
	void letGo() {
		chests.close();
		if (client.gameMode != null && client.player != null) client.gameMode.stopDestroyBlock();
		walker.reset();
		placer.reset();
		tower.reset();
		clicks.reset();
	}

	void finished(Job which, String result, boolean good) {
		if (which != job) return;
		Job last = job;
		lastResult = last.name() + ": " + result;
		tell(last, last.name() + (good ? " done: " : " stopped: ") + result);
		if (!good) waiting.clear();
		next();
	}

	/** Call at the end of every client tick. */
	void tick() {
		if (job == null) {
			if (hands.isTidying()) {
				clicks.tick();
				hands.tidyTick();
			}
			return;
		}
		LocalPlayer player = client.player;
		if (player == null || !player.isAlive() || player.isSpectator()) {
			waiting.clear();
			if (player == null) {
				job = null;
				body.stop();
				return;
			}
			over();
			return;
		}
		ticks++;
		clicks.tick();
		miner.tick();
		String danger = danger(player);
		health = player.getHealth();
		if (danger != null) {
			stop(danger);
			return;
		}
		if (walker.isGuided() && moves(keys())) {
			stop("you moved");
			return;
		}
		body.begin();
		// The player looks through something themselves.
		boolean paused = client.gui.screen() instanceof AbstractContainerScreen<?> && !chests.isBusy() && !job.usesScreens();
		if (!paused && config.eat && (eater.isEating() || eater.isHungry() && job.canPause() && player.onGround() && !chests.isBusy() && player.containerMenu == player.inventoryMenu)) {
			eater.tick();
			paused = true;
		}
		if (!paused) {
			if (!job.started) {
				job.started = true;
				String problem = job.begin();
				if (problem != null) job.fail(problem);
			} else {
				job.tick();
			}
		}
		if (job == null) return;
		walker.tick();
		body.finish();
		if (ticks % STATUS_TICKS == 0 && (paused && !eater.isEating() || job.showsStatus())) show(status() + (paused && !eater.isEating() ? " (waits until you close this)" : ""));
	}

	/** Why the work has to end at once, or null. */
	private String danger(LocalPlayer player) {
		if (player.getHealth() < config.minHealth) return "your health is low";
		if (config.stopWhenHurt && !job.expectsDamage() && player.getHealth() < health - 0.01F) return "something hurt you";
		if (player.isPassenger()) return "you sit in something";
		if (!config.stopNearPlayers) return null;
		return nearbyPlayers().stream().filter(other -> !known.contains(other.getUUID())).findFirst().map(other -> other.getName().getString() + " came close").orElse(null);
	}

	private List<? extends Player> nearbyPlayers() {
		LocalPlayer player = client.player;
		return player.level().players().stream().filter(other -> other != player && other.isAlive() && !other.isSpectator() && other.distanceTo(player) <= config.playerRange && !config.friends.contains(other.getName().getString())
				&& !(player.getTeam() != null && player.isAlliedTo(other))).toList();
	}

	void show(String message) {
		client.player.sendOverlayMessage(Component.literal(message));
	}

	/** @param message may begin with the name of the job, which is left out where the sender has the same */
	void tell(Job from, String message) {
		if (message.startsWith(from.sender() + " ")) message = capital(message.substring(from.sender().length() + 1));
		if (client.player == null) return;
		// Longer ones don't fit above the hotbar.
		if (message.length() <= SHORT) show(message);
		client.player.sendSystemMessage(Component.literal("[" + from.sender() + "] " + message));
	}

	static String capital(String text) {
		return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
	}
}
