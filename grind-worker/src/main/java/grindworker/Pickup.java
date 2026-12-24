package grindworker;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Walks over dropped items to pick them up. */
final class Pickup {
	private static final int MOST_TICKS = 100;
	/** How long it waits for things that are still falling. */
	private static final int MOST_FALLING_TICKS = 60;
	private static final double FALLING = 0.1;
	private static final int TRIES = 2;
	private static final double PICKUP_REACH = 1.4;

	private final Minecraft client = Minecraft.getInstance();
	private final Walker walker;
	private final Hands hands;
	/** How often it could not get to an item. */
	private final Map<Integer, Integer> failed = new HashMap<>();
	private ItemEntity target;
	private Goal goal;
	private int ticks;
	private int fallingTicks;

	Pickup(Walker walker, Hands hands) {
		this.walker = walker;
		this.hands = hands;
	}

	/** Goes for the nearest item. @return false when there are none left */
	boolean collect(BlockPos around, double range, Predicate<ItemStack> wanted) {
		return collect(around, new Vec3(range, range, range), wanted);
	}

	/** @param range how far to the sides, up and down */
	boolean collect(BlockPos around, Vec3 range, Predicate<ItemStack> wanted) {
		if (target != null && (!target.isAlive() || ++ticks > MOST_TICKS)) {
			if (target.isAlive()) giveUp();
			target = null;
		}
		if (target == null) {
			List<ItemEntity> items = client.level.getEntitiesOfClass(ItemEntity.class, new AABB(around).inflate(range.x, range.y, range.z), item -> item.isAlive() && tries(item) < TRIES && wanted.test(item.getItem()) && hasRoom(item.getItem()));
			// What it has not tried yet goes first. Something in the air has no spot to walk to yet.
			target = items.stream().filter(item -> !isFalling(item)).min(Comparator.comparingInt(this::tries).thenComparingDouble(item -> item.distanceToSqr(client.player))).orElse(null);
			if (target == null) return !items.isEmpty() && ++fallingTicks <= MOST_FALLING_TICKS;
			fallingTicks = 0;
			ticks = 0;
			goal = Goal.near(target.blockPosition(), PICKUP_REACH);
		}
		switch (walker.go(goal)) {
			case STUCK -> {
				giveUp();
				target = null;
			}
			// It rolled on.
			case THERE -> {
				if (target.distanceTo(client.player) > PICKUP_REACH + 0.5) goal = Goal.near(target.blockPosition(), 0.5);
			}
			case WALKING -> {}
		}
		return true;
	}

	private int tries(ItemEntity item) {
		return failed.getOrDefault(item.getId(), 0);
	}

	private void giveUp() {
		failed.merge(target.getId(), 1, Integer::sum);
	}

	private static boolean isFalling(ItemEntity item) {
		return !item.onGround() && item.getDeltaMovement().y < -FALLING;
	}

	private boolean hasRoom(ItemStack stack) {
		return hands.freeSlots() > 0 || hands.has(there -> ItemStack.isSameItemSameComponents(there, stack) && there.getCount() < there.getMaxStackSize());
	}
}
