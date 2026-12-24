package grindworker;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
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
	private static final double PICKUP_REACH = 1.4;

	private final Minecraft client = Minecraft.getInstance();
	private final Walker walker;
	private final Hands hands;
	/** Items it could not get to. */
	private final Set<Integer> given = new HashSet<>();
	private ItemEntity target;
	private Goal goal;
	private int ticks;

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
			if (target.isAlive()) given.add(target.getId());
			target = null;
		}
		if (target == null) {
			target = client.level.getEntitiesOfClass(ItemEntity.class, new AABB(around).inflate(range.x, range.y, range.z), item -> item.isAlive() && !given.contains(item.getId()) && wanted.test(item.getItem()) && hasRoom(item.getItem()))
					.stream().min(Comparator.comparingDouble(item -> item.distanceToSqr(client.player))).orElse(null);
			if (target == null) return false;
			ticks = 0;
			goal = Goal.near(target.blockPosition(), PICKUP_REACH);
		}
		switch (walker.go(goal)) {
			case STUCK -> {
				given.add(target.getId());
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

	private boolean hasRoom(ItemStack stack) {
		return hands.freeSlots() > 0 || hands.has(there -> ItemStack.isSameItemSameComponents(there, stack) && there.getCount() < there.getMaxStackSize());
	}
}
