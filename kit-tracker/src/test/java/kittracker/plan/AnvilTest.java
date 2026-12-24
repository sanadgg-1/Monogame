package kittracker.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import kittracker.plan.Anvil.Book;
import org.junit.jupiter.api.Test;

class AnvilTest {
	private static final Book PROTECTION = new Book("Protection IV", 4);
	private static final Book UNBREAKING = new Book("Unbreaking III", 3);
	private static final Book MENDING = new Book("Mending", 2);

	/** Totals worked out separately for the god set guide. */
	@Test
	void matchesTheGuide() {
		assertEquals(135, Anvil.solve(List.of(PROTECTION, UNBREAKING, MENDING), 0).xp());
		assertEquals(351, Anvil.solve(List.of(PROTECTION, UNBREAKING, MENDING, new Book("Respiration III", 6), new Book("Aqua Affinity", 2)), 0).xp());
		assertEquals(410, Anvil.solve(List.of(PROTECTION, UNBREAKING, MENDING, new Book("Feather Falling IV", 4), new Book("Depth Strider III", 6)), 0).xp());
		assertEquals(676, Anvil.solve(List.of(new Book("Sharpness V", 5), UNBREAKING, MENDING, new Book("Fire Aspect II", 4),
				new Book("Looting III", 6), new Book("Sweeping Edge III", 6)), 0).xp());
	}

	@Test
	void earlierAnvilWorkCostsMore() {
		assertTrue(Anvil.solve(List.of(MENDING), 7).xp() > Anvil.solve(List.of(MENDING), 0).xp());
		assertNull(Anvil.solve(List.of(MENDING), 63));
	}

	@Test
	void nothingToAddIsFree() {
		assertEquals(0, Anvil.solve(Collections.emptyList(), 0).xp());
	}
}
