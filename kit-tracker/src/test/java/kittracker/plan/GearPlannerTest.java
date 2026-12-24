package kittracker.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import kittracker.plan.GearPlanner.Job;
import kittracker.plan.GearPlanner.Result;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GearPlannerTest {
	private static final String HELMET = "minecraft:diamond_helmet";
	private static final String PICKAXE = "minecraft:diamond_pickaxe";
	private static final Map<String, Integer> GOD_HELMET = Map.of("minecraft:protection", 4, "minecraft:unbreaking", 3, "minecraft:mending", 1,
			"minecraft:respiration", 3, "minecraft:aqua_affinity", 1);
	private static final Gear GOD = new Gear(HELMET, GOD_HELMET, 0);
	private static GearPlanner planner;

	@BeforeAll
	static void load() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		planner = new GearPlanner(GameData.load());
	}

	private static Job onlyJob(Result result) {
		assertEquals(1, result.jobs().size(), result::toString);
		return result.jobs().getFirst();
	}

	@Test
	void newPieceNeedsEveryBook() {
		Result result = planner.plan(Map.of(GOD, 2), Map.of());
		Job job = onlyJob(result);
		assertFalse(job.owned());
		assertEquals(351, job.books().xp());
		assertEquals(702, result.demand().get(Keys.XP));
		assertEquals(2, result.demand().get(HELMET));
		assertEquals(2, result.demand().get(Keys.book("minecraft:respiration", 3)));
		assertEquals(7, result.demand().size());
	}

	@Test
	void finishedPiecesCount() {
		Result result = planner.plan(Map.of(GOD, 3), Map.of(new Gear(HELMET, GOD_HELMET, 7), 2));
		assertEquals(2, result.have().get(GOD));
		assertEquals(1, onlyJob(result).count());
	}

	@Test
	void finishesHalfDoneGear() {
		Gear half = new Gear(HELMET, Map.of("minecraft:protection", 4, "minecraft:unbreaking", 3, "minecraft:mending", 1), 3);
		Result result = planner.plan(Map.of(GOD, 1), Map.of(half, 1, Gear.clean(HELMET), 5));
		Job job = onlyJob(result);
		assertEquals(half, job.start());
		assertEquals(2, job.books().steps().size() + job.books().steps().getFirst().added().size());
		assertNull(result.demand().get(HELMET));
		assertNull(result.demand().get(Keys.book("minecraft:protection", 4)));
	}

	@Test
	void topsUpLowLevels() {
		Result result = planner.plan(Map.of(GOD, 1), Map.of(new Gear(HELMET, Map.of("minecraft:protection", 3), 0), 1));
		assertFalse(onlyJob(result).wipe());
		assertEquals(1, result.demand().get(Keys.book("minecraft:protection", 4)));
	}

	@Test
	void wipesJunkButNeverRealGear() {
		Gear junk = new Gear(HELMET, Map.of("minecraft:blast_protection", 3), 0);
		assertTrue(onlyJob(planner.plan(Map.of(GOD, 1), Map.of(junk, 1))).wipe());

		Gear fortune = new Gear(PICKAXE, Map.of("minecraft:fortune", 3, "minecraft:mending", 1), 0);
		Gear silk = new Gear(PICKAXE, Map.of("minecraft:silk_touch", 1, "minecraft:mending", 1), 0);
		Result result = planner.plan(Map.of(fortune, 1), Map.of(silk, 1));
		assertFalse(onlyJob(result).owned());
		assertEquals(1, result.unused().get(silk));

		Gear cursed = new Gear(HELMET, Map.of("minecraft:vanishing_curse", 1), 0);
		assertFalse(onlyJob(planner.plan(Map.of(GOD, 1), Map.of(cursed, 1))).owned());
	}

	@Test
	void plainGearDoesNotStealGoodGear() {
		Gear fortune = new Gear(PICKAXE, Map.of("minecraft:fortune", 3), 0);
		Result result = planner.plan(Map.of(Gear.clean(PICKAXE), 1, fortune, 1), Map.of(fortune, 1));
		assertEquals(1, result.have().get(fortune));
		assertEquals(0, result.have().get(Gear.clean(PICKAXE)));
		assertEquals(1, result.demand().get(PICKAXE));
	}

	@Test
	void netheriteStartsFromDiamond() {
		Gear netherite = new Gear("minecraft:netherite_helmet", GOD_HELMET, 0);
		Result result = planner.plan(Map.of(netherite, 2), Map.of(GOD, 1));
		assertEquals(2, result.jobs().size());
		assertTrue(result.jobs().getFirst().upgrade() && result.jobs().getFirst().owned());
		assertEquals(0, result.jobs().getFirst().books().xp());
		assertEquals(2, result.demand().get("minecraft:netherite_ingot"));
		assertEquals(1, result.demand().get(HELMET));
	}

	/** Too much anvil work already, so the grindstone is the only way. */
	@Test
	void wipesWornOutAnvilWork() {
		Gear worn = new Gear(HELMET, Map.of("minecraft:protection", 4), 63);
		assertTrue(onlyJob(planner.plan(Map.of(GOD, 1), Map.of(worn, 1))).wipe());
	}

	@Test
	void usesBooksWithSeveralEnchantments() {
		Gear both = new Gear(Keys.ENCHANTED_BOOK, Map.of("minecraft:protection", 4, "minecraft:unbreaking", 3), 1);
		Gear overlapping = new Gear(Keys.ENCHANTED_BOOK, Map.of("minecraft:mending", 1, "minecraft:unbreaking", 3), 0);
		Gear unwanted = new Gear(Keys.ENCHANTED_BOOK, Map.of("minecraft:mending", 1, "minecraft:thorns", 3), 0);
		Gear tooLow = new Gear(Keys.ENCHANTED_BOOK, Map.of("minecraft:mending", 1, "minecraft:protection", 3), 0);
		Result result = planner.plan(Map.of(GOD, 3), Map.of(both, 2, overlapping, 1, unwanted, 5, tooLow, 5, Gear.clean(HELMET), 3));
		assertEquals(3, result.jobs().stream().mapToInt(Job::count).sum());
		assertEquals(1, result.demand().get(Keys.book("minecraft:protection", 4)));
		assertNull(result.demand().get(Keys.book("minecraft:unbreaking", 3)));
		assertEquals(2, result.demand().get(Keys.book("minecraft:mending", 1)));
		assertEquals(3, result.demand().get(Keys.book("minecraft:respiration", 3)));
		assertEquals(5, result.unused().get(unwanted));
		assertEquals(5, result.unused().get(tooLow));
		assertNull(result.unused().get(both));
		Job withBoth = result.jobs().stream().filter(job -> job.needs().containsKey(Keys.book(both.enchants()))).findFirst().orElseThrow();
		assertEquals(4, withBoth.needs().keySet().stream().filter(key -> key.startsWith(Keys.ENCHANTED_BOOK)).count());
		assertEquals(2, withBoth.count());
	}
}
