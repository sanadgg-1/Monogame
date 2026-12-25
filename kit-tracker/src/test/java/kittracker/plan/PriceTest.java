package kittracker.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import kittracker.plan.Price.Trade;
import org.junit.jupiter.api.Test;

class PriceTest {
	private static final Price STICKS = new Price(32, 0, 0.05F, 0, 64);

	@Test
	void sellingOutMakesItDearer() {
		assertEquals(32, STICKS.now());
		assertEquals(57, STICKS.afterRestock(16, 16).now());
		// Never more than a stack.
		assertEquals(64, STICKS.afterRestock(16, 16).afterRestock(16, 16).now());
	}

	@Test
	void halfOfItKeepsThePrice() {
		assertEquals(32, STICKS.afterRestock(8, 16).now());
		assertEquals(32, STICKS.afterRestock(0, 16).afterRestock(16, 16).now());
	}

	@Test
	void discountsStay() {
		Price cured = new Price(20, 0, 0.2F, -15, 64);
		assertEquals(5, cured.now());
		assertEquals(53, cured.afterRestock(12, 12).now());
	}

	@Test
	void addsUpOverRestocks() {
		List<Trade> four = List.of(new Trade(STICKS, 0, 16), new Trade(STICKS, 0, 16), new Trade(STICKS, 0, 16), new Trade(STICKS, 0, 16));
		assertEquals(64 * 32, Price.total(four, 64));
		assertEquals(64 * 32 + 52 * 57, Price.total(four, 116));
		assertEquals(0, Price.total(four, 0));
	}

	@Test
	void takesTheCheapestFirst() {
		List<Trade> two = List.of(new Trade(Price.fixed(40), 0, 16), new Trade(STICKS, 10, 16));
		assertEquals(6 * 32 + 4 * 40, Price.total(two, 10));
	}

	@Test
	void endsWhereNobodySells() {
		assertEquals(0, Price.total(List.of(), 5));
		assertEquals(5 * 32, Price.total(List.of(new Trade(STICKS, 0, 0)), 5));
	}
}
