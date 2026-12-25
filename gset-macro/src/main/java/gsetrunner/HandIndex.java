package gsetrunner;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import kittracker.KitTracker;
import kittracker.Trader;
import kittracker.Tracker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.npc.villager.Villager;

/** Has the player open every villager once. It counts who is in sight, and makes those glow that are still missing. */
final class HandIndex {
	private static final int LOOK_TICKS = 10;

	private final Tracker tracker = KitTracker.tracker();
	private final BlockPos middle;
	private final int range;
	/** Who has to be opened. */
	private final Predicate<Villager> matters;
	private final String dimension = Minecraft.getInstance().level.dimension().identifier().toString();
	/** Everyone who was in sight, and whether the player has opened them. They stay when the player walks away. */
	private final Map<UUID, Boolean> seen = new HashMap<>();
	private int ticks;

	HandIndex(BlockPos middle, int range, Predicate<Villager> matters) {
		this.matters = matters;
		this.middle = middle;
		this.range = range;
		look();
	}

	private void look() {
		List<Villager> here = Sellers.nearby(middle, range).stream().filter(matters).toList();
		here.forEach(villager -> seen.put(villager.getUUID(), Sellers.isKnown(tracker, villager)));
		tracker.highlights().mark(here.stream().filter(villager -> !seen.get(villager.getUUID()))
				.map(villager -> Trader.likely(villager.getUUID(), dimension, villager.blockPosition(), Sellers.profession(villager), villager.getVillagerData().level(), List.of())).toList());
	}

	/** Call every tick. @return whether somebody is still missing */
	boolean tick() {
		if (++ticks % LOOK_TICKS == 0) look();
		return known() < all();
	}

	int known() {
		return (int) seen.values().stream().filter(known -> known).count();
	}

	int all() {
		return seen.size();
	}

	void end() {
		tracker.highlights().mark(List.of());
	}
}
