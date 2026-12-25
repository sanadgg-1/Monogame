package grindworker;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Walks over dropped items to pick them up. */
public final class Pickup {
	private static final int MOST_TICKS = 100;
	/** How long it waits for things that are still falling. */
	private static final int MOST_FALLING_TICKS = 60;
	private static final double FALLING = 0.1;
	/** Things hop a little when they are dropped. */
	private static final int POP_TICKS = 8;
	private static final int TRIES = 2;
	private static final double MOVED = 1;
	/** How long the server takes to drop something, on top of the way there and back. */
	private static final int DROP_TICKS = 8;
	private static final int MOST_DROP_TICKS = 40;
	/** So much longer it waits as long as nothing at all was dropped, because the server may be behind. */
	private static final int LATE_TICKS = 25;

	private final Minecraft client = Minecraft.getInstance();
	private final Walker walker;
	private final Hands hands;
	/** How often it could not get to an item that lay there. */
	private record Failure(int times, Vec3 at) {}

	private final Map<Integer, Failure> failed = new HashMap<>();
	private ItemEntity target;
	private Goal goal;
	private int ticks;
	private int fallingTicks;
	private int expectedAt;
	private int expectedUntil;
	/** Whether something was dropped since then. */
	private boolean dropped = true;

	public Pickup(Walker walker, Hands hands) {
		this.walker = walker;
		this.hands = hands;
	}

	/** Something was broken. What it drops shows up later, the slower the connection the later. */
	public void expect() {
		PlayerInfo player = client.getConnection().getPlayerInfo(client.player.getUUID());
		int way = player == null ? 0 : player.getLatency() / 50;
		dropped = false;
		expectedAt = client.player.tickCount;
		expectedUntil = expectedAt + Math.clamp(DROP_TICKS + 2L * way, DROP_TICKS, MOST_DROP_TICKS);
	}

	/** Goes for the nearest item. @return false when there are none left */
	public boolean collect(BlockPos around, double range, Predicate<ItemStack> wanted) {
		return collect(around, new Vec3(range, range, range), item -> wanted.test(item.getItem()));
	}

	/** @param range how far to the sides, up and down */
	public boolean collect(BlockPos around, Vec3 range, Predicate<ItemEntity> wanted) {
		int now = client.player.tickCount;
		if (!dropped && now < expectedUntil + LATE_TICKS) dropped = !client.level.getEntitiesOfClass(ItemEntity.class, new AABB(around).inflate(range.x, range.y, range.z), item -> item.tickCount <= now - expectedAt && wanted.test(item)).isEmpty();
		if (target != null && (!target.isAlive() || ++ticks > MOST_TICKS)) {
			if (target.isAlive()) giveUp();
			target = null;
		}
		if (target == null) {
			List<ItemEntity> items = client.level.getEntitiesOfClass(ItemEntity.class, new AABB(around).inflate(range.x, range.y, range.z), item -> item.isAlive() && tries(item) < TRIES && wanted.test(item) && hasRoom(item.getItem()));
			// What it has not tried yet goes first. Something in the air has no spot to walk to yet.
			target = items.stream().filter(item -> !isFalling(item)).min(Comparator.comparingInt(this::tries).thenComparingDouble(item -> item.distanceToSqr(client.player))).orElse(null);
			if (target == null) return items.isEmpty() ? now < (dropped ? expectedUntil : expectedUntil + LATE_TICKS) : ++fallingTicks <= MOST_FALLING_TICKS;
			fallingTicks = 0;
			ticks = 0;
			goal = Goal.pickup(target);
		}
		switch (walker.go(goal)) {
			case STUCK -> {
				giveUp();
				target = null;
			}
			// It rolled on.
			case THERE -> {
				if (!client.player.getBoundingBox().inflate(1, 0.5, 1).intersects(target.getBoundingBox())) goal = Goal.pickup(target);
			}
			case WALKING -> {}
		}
		return true;
	}

	/** Whether there is something it could not get to. */
	public boolean hasFailed() {
		return !failed.isEmpty();
	}

	/** Something is out of the way now, so everything gets another try. */
	public void again() {
		failed.clear();
	}

	private int tries(ItemEntity item) {
		Failure failure = failed.get(item.getId());
		// What lay on leaves falls down when they are gone, and may be easy to get then.
		return failure == null || failure.at().distanceTo(item.position()) > MOVED ? 0 : failure.times();
	}

	private void giveUp() {
		GrindWorker.LOGGER.info("Can't get to {} at {} from {}", target.getItem(), target.position(), client.player.position());
		failed.put(target.getId(), new Failure(tries(target) + 1, target.position()));
	}

	private static boolean isFalling(ItemEntity item) {
		return !item.onGround() && (item.getDeltaMovement().y < -FALLING || item.tickCount < POP_TICKS);
	}

	private boolean hasRoom(ItemStack stack) {
		return hands.freeSlots() > 0 || hands.has(there -> ItemStack.isSameItemSameComponents(there, stack) && there.getCount() < there.getMaxStackSize());
	}
}
