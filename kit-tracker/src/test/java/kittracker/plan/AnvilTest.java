package kittracker.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import kittracker.plan.Anvil.Book;
import org.junit.jupiter.api.Test;

class AnvilTest {
	private static final Book PROTECTION = new Book("Protection IV", 4, 0);
	private static final Book UNBREAKING = new Book("Unbreaking III", 3, 0);
	private static final Book MENDING = new Book("Mending", 2, 0);

	/** Totals worked out separately for the god set guide. */
	@Test
	void matchesTheGuide() {
		assertEquals(135, Anvil.solve(List.of(PROTECTION, UNBREAKING, MENDING), 0).xp());
		assertEquals(351, Anvil.solve(List.of(PROTECTION, UNBREAKING, MENDING, new Book("Respiration III", 6, 0), new Book("Aqua Affinity", 2, 0)), 0).xp());
		assertEquals(410, Anvil.solve(List.of(PROTECTION, UNBREAKING, MENDING, new Book("Feather Falling IV", 4, 0), new Book("Depth Strider III", 6, 0)), 0).xp());
		assertEquals(676, Anvil.solve(List.of(new Book("Sharpness V", 5, 0), UNBREAKING, MENDING, new Book("Fire Aspect II", 4, 0),
				new Book("Looting III", 6, 0), new Book("Sweeping Edge III", 6, 0)), 0).xp());
	}

	@Test
	void earlierAnvilWorkCostsMore() {
		assertTrue(Anvil.solve(List.of(MENDING), 7).xp() > Anvil.solve(List.of(MENDING), 0).xp());
		assertNull(Anvil.solve(List.of(MENDING), 63));
	}

	/** The two books already have one anvil use behind them, so they cost a level more each. */
	@Test
	void usedBooksCostMore() {
		Book used = new Book("Protection IV and Unbreaking III", 7, 1);
		Anvil.Result result = Anvil.solve(List.of(used, MENDING), 0);
		assertEquals(Anvil.xpForLevel(7 + 1) + Anvil.xpForLevel(2 + 3), Anvil.solve(List.of(used), 0).xp() + Anvil.xpForLevel(5));
		assertEquals(2, result.steps().size() + result.steps().getFirst().added().size());
		assertEquals(Math.min(Anvil.xpForLevel(8) + Anvil.xpForLevel(5), Math.min(Anvil.xpForLevel(2) + Anvil.xpForLevel(7 + 1 + 1), Anvil.xpForLevel(2 + 1) + Anvil.xpForLevel(9 + 3))), result.xp());
	}

	@Test
	void nothingToAddIsFree() {
		assertEquals(0, Anvil.solve(Collections.emptyList(), 0).xp());
	}
}
