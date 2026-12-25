package grindworker;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalComposite;
import baritone.api.pathing.goals.GoalNear;
import baritone.api.pathing.goals.GoalXZ;
import baritone.api.pathing.path.IPathExecutor;
import baritone.api.utils.BetterBlockPos;
import grindworker.Goal.Area;
import grindworker.Terrain.Kind;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.phys.Vec3;

/** Has Baritone walk somewhere, without breaking or placing anything. This is the only class that knows Baritone, so load it only when that is there. */
final class BaritoneGuide {
	/** From further away the places that will do can't be told apart yet. */
	private static final double IN_SIGHT = 32;
	private static final int NEAR = 10;
	private static final int LOOK_AHEAD = 4;
	private static final int SAVE_SECONDS = 3;
	private static final double LOOK_HEIGHT = 1.2;

	/** A setting of the player that is another one while this walks. */
	private record Changed<T>(Settings.Setting<T> setting, T before) {
		void undo() {
			setting.value = before;
		}
	}

	private final IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
	private final List<Changed<?>> changed = new ArrayList<>();
	private baritone.api.pathing.goals.Goal goal;
	/** Whether the goal is only close to where the player really wants to be. */
	private boolean partly;

	/**
	 * Baritone's threads go on after the game has closed. Without this the game waits for them for 15 seconds and
	 * then writes a crash report. Call it while the game is closing.
	 */
	static void endWithGame() {
		Thread game = Thread.currentThread();
		Thread end = new Thread(() -> {
			try {
				game.join();
				for (Field field : BaritoneAPI.getProvider().getPrimaryBaritone().getClass().getDeclaredFields()) {
					if (!Modifier.isStatic(field.getModifiers()) || !ExecutorService.class.isAssignableFrom(field.getType())) continue;
					field.setAccessible(true);
					ExecutorService threads = (ExecutorService) field.get(null);
					// What it still saves comes first.
					threads.shutdown();
					threads.awaitTermination(SAVE_SECONDS, TimeUnit.SECONDS);
					threads.shutdownNow();
				}
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				GrindWorker.LOGGER.warn("Could not end Baritone's threads", e);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}, "End of Baritone");
		end.setDaemon(true);
		end.start();
	}

	/** @return whether there is a place to go to */
	boolean start(Area area, boolean sprint) {
		stop();
		goal = goal(area);
		if (goal == null) return false;
		Settings settings = BaritoneAPI.getSettings();
		change(settings.allowBreak, false);
		change(settings.allowBreakAnyway, List.of());
		change(settings.allowPlace, false);
		change(settings.allowInventory, false);
		change(settings.allowWaterBucketFall, false);
		change(settings.allowSprint, sprint);
		change(settings.maxFallHeightNoWater, Math.min(3, settings.maxFallHeightNoWater.value));
		change(settings.disconnectOnArrival, false);
		change(settings.notificationOnPathComplete, false);
		// The way is worth seeing. A box around every block that would do as its end is not.
		change(settings.renderGoal, false);
		// The view follows the way smoothly by itself.
		change(settings.freeLook, true);
		List<Block> avoid = new ArrayList<>(settings.blocksToAvoid.value);
		for (Holder<Block> plate : BuiltInRegistries.BLOCK.getTagOrEmpty(BlockTags.PRESSURE_PLATES)) avoid.add(plate.value());
		change(settings.blocksToAvoid, avoid);
		baritone.getCustomGoalProcess().setGoalAndPath(goal);
		return true;
	}

	private <T> void change(Settings.Setting<T> setting, T value) {
		changed.add(new Changed<>(setting, setting.value));
		setting.value = value;
	}

	/** Stops walking and gives the player their settings back. */
	void stop() {
		if (goal == null && !baritone.getPathingBehavior().isPathing()) return;
		goal = null;
		baritone.getPathingBehavior().cancelEverything();
		changed.reversed().forEach(Changed::undo);
		changed.clear();
	}

	/** False once it has arrived or knows no way. */
	boolean isWalking() {
		return baritone.getCustomGoalProcess().isActive();
	}

	boolean hasArrived() {
		return goal != null && goal.isInGoal(baritone.getPlayerContext().playerFeet());
	}

	@Override
	public String toString() {
		return String.valueOf(goal);
	}

	/** Whether to start once more after arriving, now that it is close enough to see the place. */
	boolean isPartly() {
		return partly;
	}

	/** Where the way leads, or null while there is none. */
	Vec3 ahead() {
		IPathExecutor way = baritone.getPathingBehavior().getCurrent();
		if (way == null) return null;
		List<BetterBlockPos> steps = way.getPath().positions();
		return Vec3.atBottomCenterOf(steps.get(Math.min(steps.size() - 1, way.getPosition() + LOOK_AHEAD))).add(0, LOOK_HEIGHT, 0);
	}

	/** Whether the rest of the way goes through this door. */
	boolean leadsThrough(BlockPos door) {
		IPathExecutor way = baritone.getPathingBehavior().getCurrent();
		if (way == null) return false;
		List<BetterBlockPos> steps = way.getPath().positions();
		return steps.subList(Math.min(steps.size(), way.getPosition()), steps.size()).stream().anyMatch(step -> step.getX() == door.getX() && step.getZ() == door.getZ() && Math.abs(step.getY() - door.getY()) <= 1);
	}

	private baritone.api.pathing.goals.Goal goal(Area area) {
		LocalPlayer player = Minecraft.getInstance().player;
		BlockPos middle = area.middle();
		partly = false;
		if (area.anyHeight()) {
			partly = true;
			return new GoalXZ(middle.getX(), middle.getZ());
		}
		if (area.works() == null) return area.within() < 1 ? block(middle, player.level()) : new GoalNear(middle, (int) area.within());
		if (!middle.closerToCenterThan(player.position(), IN_SIGHT)) {
			partly = true;
			return new GoalNear(middle, NEAR + (int) area.within());
		}
		Terrain terrain = new Terrain(player.level());
		int range = (int) Math.ceil(area.within());
		List<baritone.api.pathing.goals.Goal> places = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-range, -range, -range), middle.offset(range, range, range))) {
			if (pos.distSqr(middle) > area.within() * area.within() || terrain.at(pos.immutable()).kind() != Kind.STAND || !area.works().test(pos.immutable())) continue;
			places.add(block(pos.immutable(), player.level()));
		}
		return places.isEmpty() ? null : new GoalComposite(places.toArray(baritone.api.pathing.goals.Goal[]::new));
	}

	/** Baritone counts a player on a slab as one block higher. */
	private static GoalBlock block(BlockPos feet, Level level) {
		return new GoalBlock(level.getBlockState(feet).getBlock() instanceof SlabBlock ? feet.above() : feet);
	}
}
