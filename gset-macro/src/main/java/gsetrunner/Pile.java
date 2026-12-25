package gsetrunner;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The glass panes on the ground. */
final class Pile {
	private static final double RANGE = 4;
	/** From here all of them are in sight. */
	private static final double IN_SIGHT = 24;
	/** Dropped things are gone after five minutes. */
	private static final int LASTS = 20 * 60 * 5;

	private final Minecraft client = Minecraft.getInstance();
	/** Where they were dropped, or null. */
	private BlockPos spot;
	private long droppedAt;
	/** How many were there when they were last in sight. */
	private int seen;

	static boolean isPane(ItemStack stack) {
		return stack.is(Items.GLASS_PANE) && stack.getComponentsPatch().isEmpty();
	}

	/** Within this a player picks things up without a step. */
	static AABB reach(LocalPlayer player) {
		return player.getBoundingBox().inflate(1, 0.5, 1);
	}

	void dropped(BlockPos at) {
		spot = at;
		droppedAt = client.level.getGameTime();
		count();
	}

	BlockPos spot() {
		return spot;
	}

	/** Looks for some that are left from before, around the player. */
	void lookAround() {
		if (spot != null) return;
		List<ItemEntity> there = around(client.player.position());
		if (there.isEmpty()) return;
		spot = there.getFirst().blockPosition();
		droppedAt = client.level.getGameTime();
	}

	private List<ItemEntity> around(Vec3 middle) {
		return client.level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(middle, 2 * RANGE, 2 * RANGE, 2 * RANGE), item -> item.isAlive() && isPane(item.getItem()));
	}

	/** How many lie there. From far away it is what was there before. */
	int count() {
		if (spot == null) return 0;
		if (spot.closerToCenterThan(client.player.position(), IN_SIGHT)) seen = around(Vec3.atCenterOf(spot)).stream().mapToInt(item -> item.getItem().getCount()).sum();
		else if (client.level.getGameTime() - droppedAt > LASTS) seen = 0;
		if (seen == 0 && client.level.getGameTime() - droppedAt > LASTS) spot = null;
		return seen;
	}

	/** Whether some of them come into the bag by themselves here. */
	boolean isInReach() {
		return !client.level.getEntitiesOfClass(ItemEntity.class, reach(client.player), item -> isPane(item.getItem())).isEmpty();
	}
}
