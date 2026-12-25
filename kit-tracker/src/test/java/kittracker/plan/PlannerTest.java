package kittracker.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import kittracker.plan.Method.Kind;
import kittracker.plan.Planner.Step;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class PlannerTest {
	private static Methods cured;
	private static Methods uncured;
	private static GameData data;

	@BeforeAll
	static void load() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		data = GameData.load();
		cured = new Methods(data, true);
		uncured = new Methods(data, false);
	}

	private static List<Step> plan(Map<String, Double> wants, Map<String, Double> stock) {
		return new Planner(cured, Map.of()).plan(wants, stock);
	}

	private static Step step(List<Step> steps, String output) {
		return steps.stream().filter(step -> step.output().equals(output)).findFirst().orElse(null);
	}

	private static void print(String title, List<Step> steps) {
		System.out.println("== " + title);
		for (Step step : steps) {
			System.out.printf("  %-60s need %6.0f have %5.0f x%-6.0f %s %s  ~%.0fs%n", step.output(), step.need(), step.have(), step.times(),
					step.method().how(), step.method().inputs(), step.seconds());
		}
	}

	@Test
	void picksTheTradesFromTheGuide() {
		List<Step> steps = plan(Map.of("minecraft:diamond_chestplate", 3.0), Map.of());
		print("3 diamond chestplates", steps);
		assertEquals(Kind.BUY, step(steps, "minecraft:diamond_chestplate").method().kind());
		assertEquals("Sell to a novice fletcher", step(steps, Keys.EMERALD).method().how());
		assertTrue(steps.indexOf(step(steps, "minecraft:stick")) < steps.indexOf(step(steps, Keys.EMERALD)));
	}

	@Test
	void readsPricesFromTheGame() {
		Method book = cured.of(Keys.book("minecraft:mending", 1)).getFirst();
		assertEquals(1, book.inputs().get("minecraft:book"));
		assertTrue(book.inputs().get(Keys.EMERALD) < 5, "cured mending book costs " + book.inputs());
		assertTrue(uncured.of(Keys.book("minecraft:mending", 1)).getFirst().inputs().get(Keys.EMERALD) > 10);
		assertEquals(1, cured.of(Keys.EMERALD).stream().filter(method -> method.inputs().containsKey("minecraft:iron_ingot"))
				.findFirst().orElseThrow().inputs().get("minecraft:iron_ingot"));
	}

	@Test
	void brewsSplashPotionsInOrder() {
		String potion = Keys.potion("minecraft:splash_potion", "minecraft:strong_strength");
		List<Step> steps = plan(Map.of(potion, 9.0), Map.of());
		print("9 splash strength II", steps);
		assertEquals(3, step(steps, potion).times());
		assertEquals(9, step(steps, Keys.WATER_BOTTLE).need());
		// 3 for the brews, plus blaze powder as the ingredient for strength.
		assertNotNull(step(steps, "minecraft:blaze_powder"));
		assertTrue(steps.indexOf(step(steps, Keys.WATER_BOTTLE)) < steps.indexOf(step(steps, potion)));
	}

	@Test
	void usesUpStorageFirst() {
		List<Step> steps = plan(Map.of("minecraft:golden_apple", 64.0), Map.of("minecraft:golden_apple", 60.0, "minecraft:gold_ingot", 40.0, "minecraft:apple", 2.0));
		print("64 golden apples with some in storage", steps);
		assertEquals(4, step(steps, "minecraft:golden_apple").missing());
		assertEquals(4, step(steps, "minecraft:golden_apple").times());
		assertEquals(2, step(steps, "minecraft:golden_apple").ready());
		assertEquals(null, step(steps, "minecraft:gold_ingot"));
		assertEquals(2, step(steps, "minecraft:apple").missing());
		assertTrue(plan(Map.of("minecraft:golden_apple", 64.0), Map.of("minecraft:golden_apple", 64.0)).isEmpty());
	}

	/** Mixed planks in storage all count towards a recipe that takes any planks. */
	@Test
	void anyPlanksWillDo() {
		List<Step> steps = plan(Map.of("minecraft:crafting_table", 4.0), Map.of("minecraft:birch_planks", 7.0, "minecraft:oak_planks", 9.0));
		assertEquals(1, steps.size(), steps::toString);
	}

	@Test
	void netheriteUsesTemplatesAndScrap() {
		List<Step> steps = plan(Map.of("minecraft:netherite_ingot", 4.0, "minecraft:netherite_upgrade_smithing_template", 4.0),
				Map.of("minecraft:netherite_upgrade_smithing_template", 1.0));
		print("4 netherite upgrades", steps);
		assertEquals(16, step(steps, "minecraft:ancient_debris").need());
		assertEquals("Copy one you have", step(steps, "minecraft:netherite_upgrade_smithing_template").method().how());
		assertEquals(21, step(steps, "minecraft:diamond").need());
	}

	@Test
	void respectsPickedMethods() {
		Method farm = cured.of("minecraft:gunpowder").stream().filter(method -> method.how().contains("farm")).findFirst().orElseThrow();
		List<Step> steps = new Planner(cured, Map.of("minecraft:gunpowder", farm.id())).plan(Map.of("minecraft:firework_rocket", 64.0), Map.of());
		assertEquals(farm, step(steps, "minecraft:gunpowder").method());
		assertFalse(step(plan(Map.of("minecraft:firework_rocket", 64.0), Map.of()), "minecraft:gunpowder").method().how().contains("farm"));
	}

	@Test
	void ranksWaysToGetEmeralds() {
		Map<Method, Double> ways = new Planner(cured, Map.of()).secondsEach(Keys.EMERALD);
		ways.forEach((method, seconds) -> System.out.printf("  %-45s %.1f s  %s%n", method.how(), seconds, method.inputs()));
		assertEquals(cured.of(Keys.EMERALD).size(), ways.size());
	}

	/** Picking diamonds from blocks and blocks from diamonds must not hang or loop. */
	@Test
	void survivesCircularPicks() {
		String fromBlocks = cured.of("minecraft:diamond").stream().filter(method -> method.inputs().containsKey("minecraft:diamond_block")).findFirst().orElseThrow().id();
		String fromDiamonds = cured.of("minecraft:diamond_block").getFirst().id();
		List<Step> steps = new Planner(cured, Map.of("minecraft:diamond", fromBlocks, "minecraft:diamond_block", fromDiamonds))
				.plan(Map.of("minecraft:diamond", 9.0), Map.of());
		assertFalse(steps.isEmpty());
	}

	/** Follows random plans step by step and checks that they really end with everything wanted. */
	@Test
	void randomPlansAlwaysWork() {
		Random random = new Random(7);
		List<String> outputs = cured.outputs().stream().sorted().toList();
		for (int round = 0; round < 1000; round++) {
			Map<String, Double> wants = new HashMap<>();
			for (int i = 0; i < 1 + random.nextInt(8); i++) wants.put(outputs.get(random.nextInt(outputs.size())), 1.0 + random.nextInt(200));
			Map<String, Double> stock = new HashMap<>();
			for (int i = 0; i < random.nextInt(60); i++) stock.put(outputs.get(random.nextInt(outputs.size())), 1.0 + random.nextInt(100));
			Map<String, String> picks = new HashMap<>();
			for (int i = 0; i < random.nextInt(200); i++) {
				String output = outputs.get(random.nextInt(outputs.size()));
				List<Method> options = cured.of(output);
				picks.put(output, options.get(random.nextInt(options.size())).id());
			}
			List<Step> steps = new Planner(cured, picks).plan(wants, stock);
			follow(steps, wants, stock);
		}
	}

	private static void follow(List<Step> steps, Map<String, Double> wants, Map<String, Double> stock) {
		Map<String, Double> held = new HashMap<>(stock);
		Set<String> made = new HashSet<>();
		for (int i = 0; i < steps.size(); i++) {
			Step step = steps.get(i);
			List<Step> later = steps.subList(i + 1, steps.size());
			assertTrue(made.add(step.output()), () -> step.output() + " is made twice in " + steps);
			step.method().inputs().forEach((input, amount) -> {
				double need = amount * step.times();
				for (String item : Keys.isChoice(input) ? cured.members(input) : List.of(input)) {
					double spare = held.getOrDefault(item, 0.0) - (Keys.isChoice(input) ? reserved(item, step, later, wants) : 0);
					double used = Math.max(0, Math.min(need, spare));
					held.merge(item, -used, Double::sum);
					need -= used;
				}
				double missing = need;
				assertTrue(missing < 1e-6, () -> "Not enough " + input + " (" + missing + ") for " + step + " in " + steps);
			});
			held.merge(step.output(), step.times() * step.method().count(), Double::sum);
		}
		wants.forEach((item, amount) -> assertTrue(held.getOrDefault(item, 0.0) >= amount - 1e-6, () -> "Too few " + item + " from " + steps));
	}

	/** What later steps and the wanted list need of exactly this item, beyond what is still to be made. */
	private static double reserved(String item, Step now, List<Step> later, Map<String, Double> wants) {
		double needed = wants.getOrDefault(item, 0.0) + now.method().inputs().getOrDefault(item, 0.0) * now.times();
		for (Step step : later) {
			needed += step.method().inputs().getOrDefault(item, 0.0) * step.times();
			if (step.output().equals(item)) needed -= step.times() * step.method().count();
		}
		return Math.max(0, needed);
	}

	@Test
	void craftsShulkerBoxes() {
		List<Step> steps = plan(Map.of(Keys.SHULKER_BOX, 3.0), Map.of("minecraft:shulker_shell", 7.0, "minecraft:oak_log", 6.0));
		print("3 shulker boxes", steps);
		assertEquals("minecraft:shulker_box", steps.getLast().output());
		assertEquals(Kind.CRAFT, steps.getLast().method().kind());
	}

	@Test
	void knowsWhatGoesWhereInTheGrid() {
		Step apple = step(plan(Map.of("minecraft:golden_apple", 1.0), Map.of()), "minecraft:golden_apple");
		String gold = "minecraft:gold_ingot";
		assertEquals(List.of(gold, gold, gold, gold, "minecraft:apple", gold, gold, gold, gold), cured.grid(apple.method()));
		Step ladder = step(plan(Map.of("minecraft:ladder", 1.0), Map.of()), "minecraft:ladder");
		String stick = "minecraft:stick";
		assertEquals(List.of(stick, "", stick, stick, stick, stick, stick, "", stick), cured.grid(ladder.method()));
		for (String output : cured.outputs()) {
			for (Method method : cured.of(output)) {
				List<String> grid = cured.grid(method);
				if (method.kind() != Kind.CRAFT) continue;
				assertNotNull(grid, output);
				method.inputs().forEach((input, count) -> assertEquals(count, (double) grid.stream().filter(input::equals).count(), output));
			}
		}
	}

	private static Deal sells(String output, double emeralds, String villager) {
		return new Deal(output, 1, output.startsWith(Keys.ENCHANTED_BOOK) ? Map.of(Keys.EMERALD, emeralds, "minecraft:book", 1.0) : Map.of(Keys.EMERALD, emeralds), villager, 12);
	}

	private static final Deal STICKS = new Deal(Keys.EMERALD, 1, Map.of("minecraft:stick", 20.0), "fletcher", 16);

	private static List<Step> planWith(Map<String, Double> wants, Deal... deals) {
		return new Planner(new Methods(data, List.of(deals)), Map.of()).plan(wants, Map.of());
	}

	@Test
	void usesOnlyRealTradesAtTheirPrice() {
		String mending = Keys.book("minecraft:mending", 1);
		List<Step> steps = planWith(Map.of(mending, 2.0, "minecraft:diamond_chestplate", 1.0), STICKS, sells(mending, 30, "librarian"), sells(mending, 11, "librarian"), sells("minecraft:bookshelf", 7, "librarian"));
		print("2 mending books and a chestplate from real villagers", steps);
		assertEquals(11, step(steps, mending).method().inputs().get(Keys.EMERALD));
		assertEquals(29, step(steps, Keys.EMERALD).times());
		assertEquals(29 * 20, step(steps, "minecraft:stick").need());
		assertEquals("Buy from a librarian", step(steps, "minecraft:bookshelf").method().how());
		// Nobody sells one.
		assertEquals(Kind.CRAFT, step(steps, "minecraft:diamond_chestplate").method().kind());
	}

	@Test
	void combinesBooksThatNobodySells() {
		String four = Keys.book("minecraft:protection", 4);
		String three = Keys.book("minecraft:protection", 3);
		String two = Keys.book("minecraft:protection", 2);
		List<Step> steps = planWith(Map.of(four, 1.0), STICKS, sells(two, 9, "librarian"), sells("minecraft:bookshelf", 7, "librarian"));
		print("Protection IV from Protection II", steps);
		assertEquals(Kind.COMBINE, step(steps, four).method().kind());
		assertEquals(2, step(steps, three).times());
		assertEquals(4, step(steps, two).times());
		assertTrue(steps.indexOf(step(steps, Keys.XP)) < steps.indexOf(step(steps, three)));
		// Three combines on one book would make it too dear to use.
		assertEquals(Kind.GATHER, step(planWith(Map.of(four, 1.0), STICKS, sells(Keys.book("minecraft:protection", 1), 5, "librarian")), four).method().kind());
		// Sold, but at a price that two cheaper ones beat.
		assertEquals(Kind.COMBINE, step(planWith(Map.of(four, 1.0), STICKS, sells(four, 64, "librarian"), sells(three, 10, "librarian")), four).method().kind());
		assertEquals(Kind.BUY, step(planWith(Map.of(four, 1.0), STICKS, sells(four, 20, "librarian"), sells(three, 18, "librarian")), four).method().kind());
	}

	/** Leather and sugar cane may be quicker than dear bookshelves, but a mod that trades can't get them. */
	@Test
	void leavesOutWhatNobodyIsThereToDo() {
		List<Deal> deals = List.of(STICKS, sells("minecraft:bookshelf", 30, "librarian"));
		Map<String, Double> wants = Map.of("minecraft:book", 6.0);
		List<Step> byHand = new Planner(new Methods(data, deals), Map.of()).plan(wants, Map.of());
		assertTrue(byHand.stream().anyMatch(step -> step.output().equals("minecraft:leather")), byHand.toString());
		Methods handsOff = new Methods(data, deals, true, 0);
		List<Step> alone = new Planner(handsOff, Map.of()).plan(wants, Map.of());
		assertTrue(alone.stream().anyMatch(step -> step.output().equals("minecraft:bookshelf") && step.method().kind() == Method.Kind.BUY), alone.toString());
		assertTrue(alone.stream().noneMatch(step -> step.output().equals("minecraft:leather")), alone.toString());
		// What nobody sells is still listed, and the times on screen stay real.
		assertTrue(new Planner(handsOff, Map.of()).plan(Map.of("minecraft:leather", 1.0), Map.of()).stream().anyMatch(step -> step.output().equals("minecraft:leather")));
		assertTrue(new Planner(handsOff, Map.of()).secondsEach("minecraft:leather").values().stream().allMatch(seconds -> seconds < 3600));
	}

	/** With glass panes nobody has to sell anything, so no logs are asked for. */
	@Test
	void takesEmeraldsFromElsewhere() {
		List<Deal> deals = List.of(STICKS, sells("minecraft:bookshelf", 7, "librarian"));
		Methods panes = new Methods(data, deals, true, 0.5);
		List<Step> steps = new Planner(panes, Map.of()).plan(Map.of("minecraft:bookshelf", 3.0), Map.of("minecraft:emerald", 4.0, "minecraft:stick", 64.0));
		print("3 bookshelves with emeralds from glass panes", steps);
		Step emeralds = step(steps, "minecraft:emerald");
		assertEquals(Kind.GATHER, emeralds.method().kind());
		assertEquals(17, emeralds.missing(), 1e-6);
		assertTrue(steps.stream().noneMatch(step -> step.method().kind() == Kind.SELL), steps.toString());
		assertTrue(steps.stream().noneMatch(step -> step.output().endsWith("_log") || step.output().equals("minecraft:stick")), steps.toString());
	}

	@Test
	void usesAnyWoodInStock() {
		String mending = Keys.book("minecraft:mending", 1);
		Methods real = new Methods(data, List.of(STICKS, sells(mending, 10, "librarian")));
		// 10 emeralds are 200 sticks, which are 25 logs.
		List<Step> enough = new Planner(real, Map.of()).plan(Map.of(mending, 1.0), Map.of("minecraft:spruce_log", 25.0, "minecraft:book", 1.0));
		print("Mending with 25 spruce logs", enough);
		assertTrue(enough.stream().noneMatch(step -> step.method().kind() == Kind.GATHER));
		List<Step> some = new Planner(real, Map.of()).plan(Map.of(mending, 1.0), Map.of("minecraft:spruce_log", 10.0, "minecraft:birch_log", 5.0, "minecraft:book", 1.0));
		print("Mending with 10 spruce and 5 birch logs", some);
		assertEquals(10, some.stream().filter(step -> step.method().kind() == Kind.GATHER).mapToDouble(Step::missing).sum());
	}
}
