package kittracker.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import kittracker.plan.Restock.Time;
import org.junit.jupiter.api.Test;

class RestockTest {
	private static final int NOON = 6_000;

	private static Time later(Restock restock, int ticks) {
		long time = restock.day() * Restock.DAY + restock.dayTick() + ticks;
		return new Time(restock.soldOutAt() + ticks, time / Restock.DAY, (int) (time % Restock.DAY));
	}

	@Test
	void theFirstRestockIsQuick() {
		Restock restock = new Restock(100_000, 3, NOON, 0);
		assertEquals(Restock.WALK, restock.ticksLeft(later(restock, 0)));
		assertEquals(0, restock.ticksLeft(later(restock, Restock.WALK)));
	}

	@Test
	void theSecondTakesTwoMinutes() {
		Restock restock = new Restock(100_000, 3, NOON, 1);
		assertEquals(Restock.SECOND_REST + Restock.WALK, restock.ticksLeft(later(restock, 0)));
		assertEquals(Restock.WALK, restock.ticksLeft(later(restock, Restock.SECOND_REST)));
	}

	@Test
	void theThirdWaitsForTheNextDay() {
		Restock restock = new Restock(100_000, 3, NOON, 2);
		assertEquals(Restock.DAY - NOON + Restock.WORK_STARTS + Restock.WALK, restock.ticksLeft(later(restock, 0)));
	}

	@Test
	void nobodyWorksAtNight() {
		Restock restock = new Restock(100_000, 3, 13_000, 0);
		assertEquals(Restock.DAY - 13_000 + Restock.WORK_STARTS + Restock.WALK, restock.ticksLeft(later(restock, 0)));
		// Two minutes after the late afternoon is no working time any more.
		Restock late = new Restock(100_000, 3, 8_000, 1);
		assertEquals(Restock.DAY - 8_000 + Restock.WORK_STARTS + Restock.WALK, late.ticksLeft(later(late, 0)));
	}

	@Test
	void beforeWorkItWaitsForTheMorning() {
		Restock restock = new Restock(100_000, 3, 500, 0);
		assertEquals(1_500 + Restock.WALK, restock.ticksLeft(later(restock, 0)));
	}

	@Test
	void sleepingBringsTheNextDaySooner() {
		Restock restock = new Restock(100_000, 3, 12_500, 2);
		// Asleep for five seconds, and it is morning.
		assertEquals(Restock.WORK_STARTS + Restock.WALK, restock.ticksLeft(new Time(100_100, 4, 0)));
		assertEquals(0, restock.ticksLeft(new Time(102_600, 4, Restock.WORK_STARTS + Restock.WALK)));
	}

	@Test
	void anotherWorldWithTheSameNameCountsAsRestocked() {
		assertEquals(0, new Restock(100_000, 3, NOON, 2).ticksLeft(new Time(50, 0, 50)));
	}

	@Test
	void neverCountsUp() {
		for (int times = 0; times <= 3; times++) {
			for (int dayTick = 0; dayTick < Restock.DAY; dayTick += 500) {
				Restock restock = new Restock(1_000_000, 10, dayTick, times);
				int last = Integer.MAX_VALUE;
				for (int ticks = 0; ticks <= Restock.DAY + Restock.WORK_STARTS + Restock.WALK; ticks += 100) {
					int left = restock.ticksLeft(later(restock, ticks));
					assertTrue(left <= last, "sold out at " + dayTick + " after " + times + " restocks, " + ticks + " ticks later");
					last = left;
				}
				assertEquals(0, last);
			}
		}
	}

	@Test
	void aNewDayStartsFresh() {
		Restock restock = new Restock(100_000, 3, NOON, 2);
		assertEquals(2, restock.timesBy(later(restock, 100)));
		assertEquals(0, restock.timesBy(later(restock, Restock.DAY - NOON)));
	}
}
