package sticktrader;

import java.util.List;

/**
 * Decides the next craft from slot contents alone.
 *
 * <p>Shift-clicking a crafting result throws whatever does not fit onto the floor, so every step is
 * sized to leave room for all of its output. No Minecraft types here, so it can be unit tested.
 */
public final class CraftPlanner {
	static final int STACK = 64;
	static final int PLANKS_PER_LOG = 4;
	static final int STICKS_PER_CRAFT = 4;
	/** What one villager pays until it is sold out. */
	private static final int EMERALDS = 16;

	public enum Kind { EMPTY, LOG, PLANK, STICK, EMERALD, OTHER }

	public record Slot(Kind kind, int count) {
		static final Slot EMPTY = new Slot(Kind.EMPTY, 0);
	}

	public sealed interface Step {
		/** Turn {@code logs} logs from inventory slot {@code from} into planks. */
		record Planks(int from, int logs) implements Step {}

		/** Turn one stack into sticks, using {@code crafts} planks in each of the two grid slots. */
		record Sticks(int from, int crafts) implements Step {}

		/** Turn two equal stacks into sticks, one stack in each grid slot. */
		record SticksFromPair(int first, int second, int crafts) implements Step {}
	}

	private CraftPlanner() {}

	/** The next craft to do, or null when nothing more fits or there is nothing left to craft. */
	public static Step next(List<Slot> slots) {
		int empty = 0;
		int sticks = 0;
		int stickRoom = 0;
		int emeraldRoom = 0;
		int planks = 0;
		for (Slot slot : slots) {
			switch (slot.kind()) {
				case EMPTY -> empty++;
				case STICK -> {
					sticks += slot.count();
					stickRoom += STACK - slot.count();
				}
				case EMERALD -> emeraldRoom += STACK - slot.count();
				case PLANK -> planks += slot.count();
				case LOG, OTHER -> {}
			}
		}
		// Finish planks before touching more logs, otherwise planks eat the room sticks need.
		if (planks >= 2) return sticks(slots, empty, stickRoom);
		// The emeralds need a place too, unless there is no other for sticks.
		int kept = emeraldRoom < EMERALDS && (empty > 1 || sticks >= STACK) ? 1 : 0;
		return planks(slots, empty, stickRoom, kept);
	}

	/** Whether the emeralds for {@code trades} trades and the sticks that are left over all find a place. */
	static boolean hasRoom(List<Slot> slots, int trades, int price) {
		int places = 0;
		int sticks = 0;
		int emeraldRoom = 0;
		for (Slot slot : slots) {
			if (slot.kind() == Kind.EMPTY || slot.kind() == Kind.STICK) places++;
			if (slot.kind() == Kind.STICK) sticks += slot.count();
			if (slot.kind() == Kind.EMERALD) emeraldRoom += STACK - slot.count();
		}
		return stacks(sticks - trades * price) + stacks(trades - emeraldRoom) <= places;
	}

	private static int stacks(int items) {
		return Math.ceilDiv(Math.max(0, items), STACK);
	}

	private static Step sticks(List<Slot> slots, int empty, int stickRoom) {
		for (int a = 0; a < slots.size(); a++) {
			if (slots.get(a).kind() != Kind.PLANK) continue;
			int count = slots.get(a).count();
			for (int b = a + 1; b < slots.size(); b++) {
				if (slots.get(b).kind() != Kind.PLANK || slots.get(b).count() != count) continue;
				if (count * STICKS_PER_CRAFT <= (empty + 2) * STACK + stickRoom) {
					return new Step.SticksFromPair(a, b, count);
				}
			}
		}

		Step.Sticks best = null;
		for (int i = 0; i < slots.size(); i++) {
			if (slots.get(i).kind() != Kind.PLANK) continue;
			int count = slots.get(i).count();
			int crafts = count / 2;
			// The slot the planks came from is only freed when all of them are used.
			boolean emptiesSlot = count % 2 == 0 && crafts * STICKS_PER_CRAFT <= (empty + 1) * STACK + stickRoom;
			if (!emptiesSlot) crafts = Math.min(crafts, (empty * STACK + stickRoom) / STICKS_PER_CRAFT);
			if (crafts > 0 && (best == null || crafts > best.crafts())) best = new Step.Sticks(i, crafts);
		}
		return best;
	}

	private static Step planks(List<Slot> slots, int empty, int stickRoom, int kept) {
		Step.Planks best = null;
		for (int i = 0; i < slots.size(); i++) {
			if (slots.get(i).kind() != Kind.LOG) continue;
			int count = slots.get(i).count();
			int logs = Math.min(count, logsThatFit(empty + 1, stickRoom, kept));
			// Leaving logs behind keeps their slot occupied.
			if (logs < count) logs = Math.min(logs, logsThatFit(empty, stickRoom, kept));
			if (logs > 0 && (best == null || logs > best.logs())) best = new Step.Planks(i, logs);
		}
		return best;
	}

	/** @param kept how many of the free slots the sticks may not take in the end */
	private static int logsThatFit(int free, int stickRoom, int kept) {
		int asPlanks = free * STACK / PLANKS_PER_LOG;
		int asSticks = (Math.max(0, free - kept) * STACK + stickRoom) / (PLANKS_PER_LOG / 2 * STICKS_PER_CRAFT);
		return Math.min(asPlanks, asSticks);
	}
}
