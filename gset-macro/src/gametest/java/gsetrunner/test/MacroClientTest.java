package gsetrunner.test;

import grindworker.GrindWorker;
import gsetrunner.Config;
import gsetrunner.GsetRunner;
import gsetrunner.PartHelp;
import gsetrunner.Spot;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;

/** What the player sees of the macro, and what it does with a bag full of books. */
@SuppressWarnings("UnstableApiUsage")
public final class MacroClientTest extends RunTest {
	/** Words from the names of the tests to run, or null for all. */
	private static final String CHOSEN = System.getenv("SAMPLES");
	private static final BlockPos WOOD = new BlockPos(-6, 101, 3);
	private static final BlockPos STASH = new BlockPos(8, 101, -8);
	private static final BlockPos ANVIL = new BlockPos(14, 101, -4);
	private static final BlockPos BARREL = new BlockPos(16, 101, -2);
	private static final BlockPos TREES = new BlockPos(-20, 101, 3);
	private static final BlockPos VILLAGERS = new BlockPos(3, 101, 8);
	private static final BlockPos WORKSHOP = new BlockPos(14, 101, -2);

	private static final int MARK = 7;

	private final List<Villager> hall = new ArrayList<>();

	@Override
	protected void run() {
		plugin();
		joined(() -> {
			if (isChosen("menu")) menu();
			if (isChosen("hand")) byHand();
			if (isChosen("places")) findsPlaces();
			if (isChosen("barrels")) barrels();
			if (isChosen("enough")) enough();
			if (isChosen("spare")) spare();
			if (isChosen("axe")) {
				keepsTheAxe("an axe just like the one in the kit", kitAxe());
				keepsTheAxe("a plain axe", new ItemStack(Items.DIAMOND_AXE));
			}
			if (isChosen("axe") || isChosen("broken")) losesTheAxe();
		});
	}

	private static boolean isChosen(String name) {
		return CHOSEN == null || Arrays.asList(CHOSEN.split(",")).contains(name);
	}

	private void hall() {
		hall.clear();
		hall.add(villager(-2.5, 10.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK)));
		hall.add(villager(0.5, 10.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK)));
		hall.add(villager(3.5, 10.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK)));
		hall.add(villager(6.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(20, book(Enchantments.PROTECTION, 4), 12)));
		hall.add(villager(9.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(12, book(Enchantments.UNBREAKING, 3), 12), sells(25, book(Enchantments.PROTECTION, 4), 12)));
	}

	private void workshop() {
		set(ANVIL, Blocks.ANVIL);
		set(ANVIL.west(), Blocks.CRAFTING_TABLE);
		set(BARREL, Blocks.BARREL);
		set(BARREL.south(), Blocks.BARREL);
	}

	private void places() {
		context.runOnClient(client -> {
			PartHelp.forgetPlaces();
			PartHelp.place(Spot.TREES, TREES);
			PartHelp.place(Spot.WOOD, WOOD);
			PartHelp.place(Spot.VILLAGERS, VILLAGERS);
			PartHelp.place(Spot.WORKSHOP, WORKSHOP);
			PartHelp.place(Spot.STASH, STASH);
		});
		context.waitTicks(20);
	}

	private int[] sums() {
		return context.computeOnClient(client -> PartHelp.sums());
	}

	private String stage() {
		return context.computeOnClient(client -> PartHelp.stage());
	}

	/** Every page of the menu, and the buttons that matter. */
	private void menu() {
		fresh();
		patch(-24, -7, 3, 2);
		hall();
		workshop();
		chest(WOOD, Blocks.CHEST, false, new ItemStack(Items.SPRUCE_LOG, 64));
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET));
		kit(2, helmet());
		places();
		context.runOnClient(client -> GrindWorker.config().treePlugin = false);
		openScreen("key.gsetrunner.menu");
		check("the key opens the menu", () -> screenName().equals("MacroScreen"));
		// The window is centered and as large as it fits.
		int[] window = context.computeOnClient(client -> {
			int width = Math.min(client.getWindow().getGuiScaledWidth() - 20, 470);
			int height = Math.min(client.getWindow().getGuiScaledHeight() - 20, 290);
			return new int[] {(client.getWindow().getGuiScaledWidth() - width) / 2, (client.getWindow().getGuiScaledHeight() - height) / 2, width, height};
		});
		List<String> pages = List.of("macro", "emeralds", "places", "villagers", "settings", "log");
		for (int i = 0; i < pages.size(); i++) {
			clickAt(window[0] + 30, window[1] + 28 + 20 * i + 10);
			context.waitTicks(3);
			context.takeScreenshot("menu-" + pages.get(i));
		}
		// Rows are 24 high and 9 more for every other line of help, with 3 between them.
		clickAt(window[0] + 30, window[1] + 28 + 20 + 10);
		int second = window[1] + 28 + 33 + 3;
		clickAt(window[0] + 150, second + 24 + 3 + 10);
		check("the third row of Emeralds is the mode in which the server fells the trees", () -> context.computeOnClient(client -> GrindWorker.config().treePlugin && !GsetRunner.config().panes));
		clickAt(window[0] + 150, window[1] + 28 + 10);
		check("the first row is the glass panes", () -> context.computeOnClient(client -> GsetRunner.config().panes));
		context.waitTicks(3);
		context.takeScreenshot("menu-emeralds-panes");
		clickAt(window[0] + 150, second + 10);
		check("the second row is the vanilla mode", () -> context.computeOnClient(client -> !GrindWorker.config().treePlugin && !GsetRunner.config().panes));
		clickAt(window[0] + 30, window[1] + 28 + 10);
		clickAt(window[0] + 150, window[1] + 28 + 10);
		check("the first row of Macro makes only emeralds", () -> context.computeOnClient(client -> GsetRunner.config().macro == Config.Macro.EMERALDS));
		context.waitTicks(3);
		context.takeScreenshot("menu-macro-emeralds");
		clickAt(window[0] + 40, window[1] + window[3] - 17);
		context.waitTicks(5);
		check("without an emerald stash it does not start, and says so", () -> context.computeOnClient(client -> client.gui.screen() != null && !PartHelp.isActive()));
		context.takeScreenshot("menu-no-stash");
		context.runOnClient(client -> GsetRunner.config().macro = Config.Macro.BOTH);
		clickAt(window[0] + 40, window[1] + window[3] - 17);
		context.waitTicks(5);
		check("the button starts the macro and closes the menu", () -> context.computeOnClient(client -> client.gui.screen() == null && PartHelp.isActive()));
		context.waitTicks(40);
		context.takeScreenshot("panel-start");
		press("key.gsetrunner.run");
		context.waitTicks(3);
		check("the key stops it", () -> !context.computeOnClient(client -> PartHelp.isActive()));
		openScreen("key.gsetrunner.menu");
		clickAt(window[0] + 30, window[1] + 28 + 20 * 5 + 10);
		clickAt(window[0] + 150, window[1] + 28 + 10);
		context.waitTicks(3);
		context.takeScreenshot("menu-log-copied");
		check("the button copies the log of the last run", () -> context.computeOnClient(client -> client.keyboardHandler.getClipboard()).contains("GSET Macro log"));
		close();
	}

	/** The player opens everyone, and the macro counts along. */
	private void byHand() {
		fresh();
		hall();
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET));
		kit(1, helmet());
		places();
		context.runOnClient(client -> PartHelp.indexByHand(true));
		press("key.gsetrunner.run");
		context.waitTicks(15);
		context.takeScreenshot("by-hand");
		check("counts everyone in sight", () -> "0 of 5".equals(context.computeOnClient(client -> PartHelp.indexed())) && !isBusy());
		for (int i = 0; i < hall.size(); i++) {
			approach(hall.get(i));
			open(hall.get(i));
			context.waitTicks(5);
			close();
			int known = i + 1;
			if (known < hall.size()) check("counts up to " + known, () -> (known + " of 5").equals(context.computeOnClient(client -> PartHelp.indexed())));
			if (known == 2) context.takeScreenshot("by-hand-2");
		}
		context.waitTicks(20);
		check("starts by itself after the last one", () -> context.computeOnClient(client -> PartHelp.indexed()) == null && isBusy());
		context.waitTicks(60);
		check("opens nobody again", () -> !stage().equals("Index"));
		press("key.gsetrunner.run");
		context.runOnClient(client -> PartHelp.indexByHand(false));
		context.waitTicks(5);
	}

	/** Nothing was shown to it, and it finds the villagers and the workshop. */
	private void findsPlaces() {
		fresh();
		hall();
		workshop();
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET));
		kit(1, helmet());
		context.runOnClient(client -> PartHelp.forgetPlaces());
		press("key.gsetrunner.run");
		context.waitTicks(20);
		check("finds the villagers", () -> context.computeOnClient(client -> PartHelp.placeOf(Spot.VILLAGERS)) != null);
		check("finds the workshop by its anvil", () -> ANVIL.equals(context.computeOnClient(client -> PartHelp.placeOf(Spot.WORKSHOP))));
		check("starts right away", this::isBusy);
		context.takeScreenshot("found-places");
		press("key.gsetrunner.run");
		context.waitTicks(5);
	}

	private ItemStack kitAxe() {
		return enchant(enchant(new ItemStack(Items.DIAMOND_AXE), Enchantments.EFFICIENCY, 5), Enchantments.UNBREAKING, 3);
	}

	/** The bag has plenty of room, so nothing has to go to the barrels. And the axe in use is not the one for the kit. */
	private void keepsTheAxe(String test, ItemStack axe) {
		bringAxe(axe);
		int before = chat().size();
		int[] least = {1};
		int[] stowed = {0};
		boolean[] stopped = {false};
		startRun();
		Runnable watch = () -> {
			least[0] = Math.min(least[0], carried(MacroClientTest::isMarked));
			stowed[0] = Math.max(stowed[0], inChest(BARREL, stack -> true) + inChest(BARREL.south(), stack -> true) + inChest(WOOD, stack -> !stack.is(Items.SPRUCE_SAPLING)));
			// Somebody stops it while the other axe is in the bag too.
			if (stopped[0] || carried(stack -> stack.is(Items.DIAMOND_AXE) && !isMarked(stack) && stack.isEnchanted()) == 0) return;
			// The anvil may still be open, and keys do nothing then.
			if (context.computeOnClient(client -> client.gui.screen() != null)) return;
			press("key.gsetrunner.run");
			context.waitTicks(2);
			stopped[0] = !isBusy();
		};
		await(test, 6000, watch);
		check(test + ": was stopped with both axes in the bag", () -> stopped[0] && result().contains("stopped") && inChest(STASH, stack -> stack.is(Items.DIAMOND_AXE)) == 0);
		startRun();
		await(test + ", again", 6000, watch);
		fells = false;
		context.runOnClient(client -> GrindWorker.config().treePlugin = false);
		check(test + ": stays in the bag all the time", () -> least[0] == 1);
		check(test + ": nothing goes to the barrels", () -> stowed[0] == 0);
		check(test + ": the other one is ready", () -> inChest(STASH, stack -> isLike(stack, kitAxe()) && !isMarked(stack)) == 1);
		check(test + ": so is the helmet", () -> inChest(STASH, stack -> isLike(stack, helmet())) == 1);
		check(test + ": the kit is complete", () -> result().contains("your kit is ready"));
		check(test + ": says that it does not count", () -> chat().stream().skip(before).anyMatch(line -> line.contains("I leave these in your bag") && line.contains("Diamond Axe")));
		check(test + ": cuts one log", () -> cut == 1);
	}

	/** A kit with an axe, and one of the player's in the bag. */
	private void bringAxe(ItemStack axe) {
		fresh();
		patch(-24, -7, 2, 2);
		hall();
		hall.add(villager(12.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(9, book(Enchantments.EFFICIENCY, 5), 12)));
		workshop();
		chest(WOOD, Blocks.CHEST, false, new ItemStack(Items.SPRUCE_SAPLING, 16));
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_AXE));
		kit(1, helmet(), kitAxe());
		// Nobody but the test looks at this.
		axe.set(DataComponents.REPAIR_COST, MARK);
		give(axe, new ItemStack(Items.COOKED_BEEF, 32), new ItemStack(Items.DIAMOND_HELMET), book(Enchantments.PROTECTION, 4), new ItemStack(Items.BOOK, 8));
		onServer(() -> player().setExperienceLevels(200));
		places();
		context.runOnClient(client -> GrindWorker.config().treePlugin = true);
		fells = true;
		cut = 0;
	}

	/** When the player's axe breaks, the new one for the kit must not take its place. */
	private void losesTheAxe() {
		String test = "an axe that breaks";
		ItemStack worn = kitAxe();
		worn.setDamageValue(worn.getMaxDamage() - 60);
		bringAxe(worn);
		boolean[] broke = {false};
		startRun();
		await(test, 6000, () -> {
			if (broke[0] || !status().contains("Trades")) return;
			broke[0] = true;
			onServer(() -> player().getInventory().getNonEquipmentItems().stream().filter(MacroClientTest::isMarked).forEach(stack -> stack.setCount(0)));
		});
		fells = false;
		context.runOnClient(client -> GrindWorker.config().treePlugin = false);
		check(test + ": broke before the other one was made", () -> broke[0] && carried(MacroClientTest::isMarked) == 0);
		check(test + ": the one for the kit is ready", () -> inChest(STASH, stack -> isLike(stack, kitAxe()) && !isMarked(stack)) == 1);
		check(test + ": the kit is complete", () -> result().contains("your kit is ready"));
	}

	private static boolean isMarked(ItemStack stack) {
		return stack.is(Items.DIAMOND_AXE) && stack.getOrDefault(DataComponents.REPAIR_COST, 0) == MARK;
	}

	/** Books and helmets are in the way in a bag that is half full. They have to be in the barrels before the first tree falls. */
	private void barrels() {
		fresh();
		patch(-24, -7, 4, 3);
		hall();
		// All of them together don't buy enough before they restock, and then they ask for more.
		hall.add(villager(-5.5, 10.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK)));
		workshop();
		chest(WOOD, Blocks.CHEST, false, new ItemStack(Items.SPRUCE_LOG, 40), new ItemStack(Items.SPRUCE_SAPLING, 64));
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.ANVIL, 2));
		kit(6, helmet());
		List<ItemStack> bag = new ArrayList<>(List.of(enchant(new ItemStack(Items.DIAMOND_AXE), Enchantments.EFFICIENCY, 5), new ItemStack(Items.COOKED_BEEF, 32)));
		for (int i = 0; i < 4; i++) bag.add(new ItemStack(Items.DIAMOND_HELMET));
		for (int i = 0; i < 2; i++) bag.add(book(Enchantments.PROTECTION, 4));
		for (int i = 0; i < 3; i++) bag.add(book(Enchantments.UNBREAKING, 3));
		bag.add(new ItemStack(Items.BOOK, 20));
		for (int i = 0; i < 14; i++) bag.add(new ItemStack(Items.SAND, 64));
		give(bag.toArray(ItemStack[]::new));
		onServer(() -> player().setExperienceLevels(200));
		places();
		context.runOnClient(client -> GrindWorker.config().treePlugin = true);
		fells = true;
		cut = 0;
		startRun();
		Set<String> stages = new LinkedHashSet<>();
		int[] most = {0};
		int[] stowed = {0};
		int[] waits = {0};
		int[] trips = {0};
		String[] last = {""};
		int[][] first = {null};
		double[] pace = {0, 0};
		await("six helmets", 12000, () -> {
			String stage = stage();
			// Once each time, because a restock without a trade before it makes everything cheaper again.
			if (stage.equals("Waiting") && ++waits[0] % 100 == 0) onServer(() -> hall.stream().filter(villager -> villager.getOffers().stream().anyMatch(offer -> offer.getUses() > 0)).forEach(Villager::restock));
			if (stage.equals("Wood") && !last[0].equals("Wood")) trips[0]++;
			last[0] = stage;
			if (stages.add(stage)) {
				context.waitTicks(10);
				context.takeScreenshot("panel-" + stage.toLowerCase().replace(' ', '-'));
			}
			if (stage.equals("Wood") && status().matches(".*\\d+ trees?, .*")) {
				most[0] = Math.max(most[0], carried(stack -> stack.is(Items.ENCHANTED_BOOK) || stack.is(Items.DIAMOND_HELMET) || stack.is(Items.BOOK)));
				stowed[0] = Math.max(stowed[0], inChest(BARREL, stack -> true) + inChest(BARREL.south(), stack -> true));
				if (first[0] == null) first[0] = sums();
			}
			if (pace[0] == 0 && first[0] != null) pace[0] = context.computeOnClient(client -> PartHelp.perHour());
			if (!stage.isEmpty() && first[0] != null) pace[1] = context.computeOnClient(client -> PartHelp.perHour());
		});
		fells = false;
		context.runOnClient(client -> GrindWorker.config().treePlugin = false);
		System.out.println("RESULT log stages " + stages + ", at the first tree " + Arrays.toString(first[0]) + ", per hour " + pace[0] + " to " + pace[1] + ", cut " + cut + ", in the barrels " + stowed[0]);
		check("carries no books or gear while it chops", () -> most[0] == 0);
		check("they wait in the barrels", () -> stowed[0] == 4 + 5 + 20);
		// Four books with Protection and three with Unbreaking are missing. The fletchers buy 64 times for 32 sticks, and 52 times for 57 after that.
		int price = Math.ceilDiv(64 * 32 + 52 * 57, 116);
		check("knows what the kits take", () -> first[0][0] == 4 * 20 + 3 * 12 && first[0][1] == 0 && first[0][2] == 40 * 8 / price);
		check("chops only what is missing", () -> first[0][3] == (int) Math.ceil((116 * price / 8.0 - 40) * 1.05 - 1e-6));
		check("goes to the trees once", () -> trips[0] == 1);
		check("says how many an hour gives", () -> pace[0] > 0 && pace[1] > 0);
		check("cuts one log", () -> cut == 1);
		check("fills the whole rectangle with saplings", () -> server.computeOnServer(s -> BlockPos.betweenClosedStream(-24, 101, -7, -17, 101, -2).allMatch(pos -> level().getBlockState(pos).is(BlockTags.SAPLINGS))));
		check("makes all of them", () -> inChest(STASH, stack -> isLike(stack, helmet())) == 6);
		check("nothing was dropped", () -> dropped(stack -> !stack.is(ItemTags.LOGS) && !stack.is(ItemTags.SAPLINGS) && !stack.is(Items.STICK) && !stack.is(Items.APPLE)) == 0);
	}

	/** Six helmets are more than an anvil is sure to last for. */
	private void spare() {
		check("warns when nothing is there to replace the anvil", () -> isWarnedOfAnvil(new ItemStack(Items.IRON_INGOT, 30)));
		check("does not when there is enough iron", () -> !isWarnedOfAnvil(new ItemStack(Items.IRON_BLOCK, 4)));
	}

	private boolean isWarnedOfAnvil(ItemStack there) {
		fresh();
		hall();
		workshop();
		chest(WOOD, Blocks.CHEST, false, new ItemStack(Items.SPRUCE_LOG, 64));
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET, 1), there);
		kit(6, helmet());
		places();
		int before = chat().size();
		startRun();
		await("the sums", 2000, () -> {
			if (sums() != null && chat().stream().skip(before).anyMatch(line -> line.contains("The kit takes"))) press("key.gsetrunner.run");
		});
		return chat().stream().skip(before).anyMatch(line -> line.contains("Put a spare one or 31 iron ingots in your stash chest"));
	}

	/** What the macro has said so far. */
	private static List<String> chat() {
		try (var lines = Files.lines(FabricLoader.getInstance().getGameDir().resolve("logs/latest.log"))) {
			return lines.filter(line -> line.contains("[CHAT] [GSET Macro]")).toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The wood chest has enough, so every tree stays. */
	private void enough() {
		fresh();
		patch(-24, -7, 2, 2);
		hall();
		workshop();
		chest(WOOD, Blocks.CHEST, false, new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64));
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.BOOK, 2));
		kit(1, helmet());
		give(new ItemStack(Items.DIAMOND_AXE), new ItemStack(Items.COOKED_BEEF, 16));
		onServer(() -> player().setExperienceLevels(40));
		places();
		int trunks = logsOfPatch();
		startRun();
		Set<String> stages = new LinkedHashSet<>();
		List<String> order = new ArrayList<>();
		await("a helmet with enough wood", 6000, () -> {
			stages.add(stage());
			String now = status();
			if (order.size() < 2 && now.contains("your wood chest") && !order.contains("wood")) order.add("wood");
			if (order.size() < 2 && now.contains("opens villager") && !order.contains("villager")) order.add("villager");
		});
		System.out.println("RESULT log stages " + stages + ", first " + order);
		check("looks into the wood chest first", () -> order.getFirst().equals("wood"));
		check("leaves the trees alone", () -> !stages.contains("Wood") && logsOfPatch() == trunks);
		check("makes the helmet from the chest", () -> inChest(STASH, stack -> isLike(stack, helmet())) == 1);
	}

	private int logsOfPatch() {
		return server.computeOnServer(s -> (int) BlockPos.betweenClosedStream(-24, 101, -7, -21, 101, -4).filter(pos -> level().getBlockState(pos).is(BlockTags.LOGS)).count());
	}
}
