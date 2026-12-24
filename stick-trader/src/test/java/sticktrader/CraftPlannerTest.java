package sticktrader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import sticktrader.CraftPlanner.Kind;
import sticktrader.CraftPlanner.Slot;
import sticktrader.CraftPlanner.Step;

class CraftPlannerTest {
	private static List<Slot> inventory(int logStacks, int emptySlots) {
		List<Slot> slots = new ArrayList<>(Collections.nCopies(36, new Slot(Kind.OTHER, 1)));
		for (int i = 0; i < logStacks; i++) slots.set(i, new Slot(Kind.LOG, 64));
		for (int i = 0; i < emptySlots; i++) slots.set(logStacks + i, Slot.EMPTY);
		return slots;
	}

	private static int empty(List<Slot> slots) {
		return (int) slots.stream().filter(s -> s.kind() == Kind.EMPTY).count();
	}

	private static int total(List<Slot> slots, Kind kind) {
		return slots.stream().filter(s -> s.kind() == kind).mapToInt(Slot::count).sum();
	}

	/** Shift-click output: top up matching stacks, then empty slots. Returns what falls on the floor. */
	private static int add(List<Slot> slots, Kind kind, int count) {
		for (Kind target : new Kind[] {kind, Kind.EMPTY}) {
			for (int i = slots.size() - 1; i >= 0 && count > 0; i--) {
				if (slots.get(i).kind() != target) continue;
				int moved = Math.min(count, 64 - slots.get(i).count());
				if (moved > 0) slots.set(i, new Slot(kind, slots.get(i).count() + moved));
				count -= moved;
			}
		}
		return count;
	}

	private static void take(List<Slot> slots, int i, int count) {
		int left = slots.get(i).count() - count;
		assertTrue(left >= 0, "took more than the slot holds");
		slots.set(i, left == 0 ? Slot.EMPTY : new Slot(slots.get(i).kind(), left));
	}

	/** Runs every step, checking that nothing is ever dropped. Returns the number of steps. */
	private static int run(List<Slot> slots) {
		int steps = 0;
		for (Step step; (step = CraftPlanner.next(slots)) != null; steps++) {
			assertTrue(steps < 500, "never finishes");
			int dropped = switch (step) {
				case Step.Planks p -> {
					take(slots, p.from(), p.logs());
					yield add(slots, Kind.PLANK, p.logs() * 4);
				}
				case Step.Sticks s -> {
					take(slots, s.from(), s.crafts() * 2);
					yield add(slots, Kind.STICK, s.crafts() * 4);
				}
				case Step.SticksFromPair p -> {
					take(slots, p.first(), p.crafts());
					take(slots, p.second(), p.crafts());
					yield add(slots, Kind.STICK, p.crafts() * 4);
				}
			};
			assertEquals(0, dropped, "dropped items on " + step);
		}
		return steps;
	}

	@Test
	void oneStackOfLogsBecomesEightStacksOfSticks() {
		List<Slot> slots = inventory(1, 8);
		assertEquals(3, run(slots));
		assertEquals(512, total(slots, Kind.STICK));
		assertEquals(0, total(slots, Kind.LOG) + total(slots, Kind.PLANK));
	}

	@Test
	void leavesOneSlotForEmeraldsAndKeepsTheRestAsLogs() {
		List<Slot> slots = inventory(27, 9);
		run(slots);
		assertEquals(1, empty(slots));
		assertEquals(0, total(slots, Kind.PLANK));
		assertEquals(27 * 64 * 8, total(slots, Kind.LOG) * 8 + total(slots, Kind.STICK));
		assertTrue(total(slots, Kind.STICK) >= 8 * 64);
	}

	@Test
	void fillsEverySlotWhenEmeraldsHaveAPlace() {
		List<Slot> slots = inventory(27, 9);
		slots.set(27, new Slot(Kind.EMERALD, 48));
		run(slots);
		assertEquals(0, empty(slots));
		assertTrue(total(slots, Kind.STICK) >= 8 * 64);
		slots = inventory(27, 9);
		slots.set(27, new Slot(Kind.EMERALD, 49));
		run(slots);
		assertEquals(1, empty(slots));
	}

	@Test
	void usesTheOnlyFreeSlotForSticks() {
		List<Slot> slots = inventory(35, 1);
		run(slots);
		assertEquals(64, total(slots, Kind.STICK));
	}

	@Test
	void knowsWhenSellingLeavesTooMuch() {
		List<Slot> sticks = new ArrayList<>(Collections.nCopies(36, new Slot(Kind.STICK, 64)));
		// 56 of 64 are sold, so eight sticks and two emeralds would share a slot.
		assertFalse(CraftPlanner.hasRoom(sticks, 2, 28));
		assertTrue(CraftPlanner.hasRoom(sticks, 2, 32));
		assertTrue(CraftPlanner.hasRoom(sticks, 16, 28));
		sticks.set(0, new Slot(Kind.EMERALD, 62));
		assertTrue(CraftPlanner.hasRoom(sticks, 2, 28));
		assertFalse(CraftPlanner.hasRoom(sticks, 3, 20));
	}

	@Test
	void completelyFullInventoryDoesNothing() {
		assertNull(CraftPlanner.next(inventory(36, 0)));
	}

	@Test
	void smallLogStackCanUseItsOwnSlot() {
		List<Slot> slots = inventory(0, 0);
		slots.set(0, new Slot(Kind.LOG, 8));
		run(slots);
		assertEquals(64, total(slots, Kind.STICK));
	}

	@Test
	void randomInventoriesNeverDropOrLoseItems() {
		Random random = new Random(1);
		Kind[] kinds = Kind.values();
		for (int round = 0; round < 20_000; round++) {
			List<Slot> slots = new ArrayList<>();
			for (int i = 0; i < 36; i++) {
				Kind kind = kinds[random.nextInt(kinds.length)];
				slots.add(kind == Kind.EMPTY ? Slot.EMPTY : new Slot(kind, 1 + random.nextInt(64)));
			}
			int before = total(slots, Kind.LOG) * 8 + total(slots, Kind.PLANK) * 2 + total(slots, Kind.STICK);
			run(slots);
			assertEquals(before, total(slots, Kind.LOG) * 8 + total(slots, Kind.PLANK) * 2 + total(slots, Kind.STICK));
			// Finished means out of wood or out of room, never stuck in between.
			boolean outOfWood = total(slots, Kind.LOG) == 0 && total(slots, Kind.PLANK) < 2;
			assertTrue(outOfWood || empty(slots) <= 1, slots.toString());
		}
	}
}
