package kittracker.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class KitPlanTest {
	private static final Gear HELMET = new Gear("minecraft:diamond_helmet", Map.of("minecraft:protection", 4, "minecraft:mending", 1), 0);
	private static final Thing APPLES = new Thing.Plain("minecraft:golden_apple");
	private static final Thing BOX = new Thing.Plain(Keys.SHULKER_BOX);
	private static final Map<Thing, Integer> KIT = new LinkedHashMap<>(Map.of(HELMET, 1, APPLES, 16, BOX, 1));
	private static GameData data;
	private static Methods methods;

	@BeforeAll
	static void load() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		data = GameData.load();
		methods = new Methods(data, true);
	}

	private static KitPlan plan(int kits, Stock stock) {
		return KitPlan.make(KIT, kits, stock, data, methods, Map.of());
	}

	@Test
	void countsWholeKits() {
		Stock stock = new Stock();
		stock.add(HELMET, 5);
		stock.add(APPLES, 40);
		stock.add(new Thing.Plain("minecraft:red_shulker_box"), 2);
		stock.add(new Thing.Plain("minecraft:shulker_box"), 1);
		KitPlan plan = plan(4, stock);
		assertEquals(2, plan.complete());
		assertEquals(new KitPlan.Line(4, 4), plan.lines().get(HELMET));
		assertEquals(new KitPlan.Line(64, 40), plan.lines().get(APPLES));
		assertEquals(new KitPlan.Line(4, 3), plan.lines().get(BOX));
		assertTrue(plan.jobs().isEmpty());
	}

	@Test
	void nothingLeftToDo() {
		Stock stock = new Stock();
		KIT.forEach((thing, count) -> stock.add(thing == BOX ? new Thing.Plain("minecraft:shulker_box") : thing, count * 3));
		KitPlan plan = plan(3, stock);
		assertEquals(3, plan.complete());
		assertTrue(plan.steps().isEmpty() && plan.jobs().isEmpty());
	}

	@Test
	void recognisesPackedKits() {
		Stock box = new Stock();
		box.add(HELMET, 1);
		box.add(APPLES, 15);
		assertFalse(KitPlan.holdsKit(KIT, box, data, methods));
		box.add(APPLES, 1);
		assertTrue(KitPlan.holdsKit(KIT, box, data, methods));
	}

	@Test
	void planIsQuickEnoughToRedoEverySecond() {
		plan(50, new Stock());
		long start = System.nanoTime();
		for (int i = 0; i < 20; i++) plan(50, new Stock());
		double each = (System.nanoTime() - start) / 20e6;
		System.out.println("One plan takes " + each + " ms");
		assertTrue(each < 50, each + " ms");
	}
}
