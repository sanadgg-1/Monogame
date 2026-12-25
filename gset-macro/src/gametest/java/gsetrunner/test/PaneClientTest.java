package gsetrunner.test;

import gsetrunner.Config;
import gsetrunner.GsetRunner;
import gsetrunner.PartHelp;
import gsetrunner.Spot;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/** Emeralds out of emeralds: glass from librarians, panes at the crafting table, and back to emeralds at the cartographer. */
@SuppressWarnings("UnstableApiUsage")
public final class PaneClientTest extends RunTest {
	private static final String CHOSEN = System.getenv("SAMPLES");
	private static final BlockPos EMERALDS = new BlockPos(-8, 101, 2);
	private static final BlockPos STASH = new BlockPos(8, 101, -8);
	private static final BlockPos TABLE = new BlockPos(5, 101, 10);
	private static final BlockPos ANVIL = new BlockPos(12, 101, -4);

	/** Has new stock whenever it is opened, as on servers with infinite restock. */
	private static final class Endless extends Villager {
		Endless(Level level) {
			super(EntityTypes.VILLAGER, level);
		}

		@Override
		public void openTradingScreen(Player player, Component name, int level) {
			getOffers().forEach(MerchantOffer::resetUses);
			super.openTradingScreen(player, name, level);
		}
	}

	@Override
	protected void run() {
		joined(() -> {
			if (isChosen("endless")) endless();
			if (isChosen("few")) few();
			if (isChosen("full")) full();
			if (isChosen("limited")) limited();
			if (isChosen("apart")) apart();
			if (isChosen("asks")) asks();
			if (isChosen("blocks")) blocks();
			if (isChosen("hall")) hall();
			if (isChosen("stop")) stops();
			if (isChosen("hang")) hangs();
			if (isChosen("gsets")) gsets(Config.Macro.GSETS, new ItemStack(Items.EMERALD, 64), new ItemStack(Items.EMERALD, 64), new ItemStack(Items.EMERALD, 64), new ItemStack(Items.EMERALD, 64));
			if (isChosen("packed")) gsets(Config.Macro.GSETS, new ItemStack(Items.EMERALD, 7), new ItemStack(Items.EMERALD_BLOCK, 40));
			if (isChosen("both")) gsets(Config.Macro.BOTH, new ItemStack(Items.EMERALD, 5));
		});
	}

	private static boolean isChosen(String name) {
		return CHOSEN == null || Arrays.asList(CHOSEN.split(",")).contains(name);
	}

	private static MerchantOffer glass(int count) {
		return new MerchantOffer(new ItemCost(Items.EMERALD), new ItemStack(Items.GLASS, count), 12, 10, 0.05F);
	}

	private static MerchantOffer panes(int count) {
		return new MerchantOffer(new ItemCost(Items.GLASS_PANE, count), new ItemStack(Items.EMERALD), 12, 10, 0.05F);
	}

	private Villager endless(double x, double z, ResourceKey<VillagerProfession> profession, MerchantOffer... trades) {
		return server.computeOnServer(s -> {
			Endless villager = new Endless(level());
			villager.setPos(x, 101, z);
			villager.setNoAi(true);
			villager.setVillagerXp(500);
			villager.setVillagerData(villager.getVillagerData().withProfession(registries, profession).withLevel(5));
			MerchantOffers offers = new MerchantOffers();
			offers.addAll(List.of(trades));
			villager.setOffers(offers);
			level().addFreshEntity(villager);
			return villager;
		});
	}

	private void start(Config.Macro macro) {
		context.runOnClient(client -> {
			PartHelp.forgetPlaces();
			PartHelp.place(Spot.EMERALDS, EMERALDS);
			PartHelp.place(Spot.VILLAGERS, new BlockPos(2, 101, 8));
			PartHelp.place(Spot.WORKSHOP, new BlockPos(12, 101, -2));
			PartHelp.place(Spot.STASH, STASH);
			GsetRunner.config().macro = macro;
			GsetRunner.config().panes = true;
			client.options.pauseOnLostFocus = false;
		});
		context.waitTicks(20);
		startRun();
	}

	private int emeralds() {
		return inChest(EMERALDS, stack -> stack.is(Items.EMERALD)) + carried(Items.EMERALD) + 9 * (inChest(EMERALDS, stack -> stack.is(Items.EMERALD_BLOCK)) + carried(Items.EMERALD_BLOCK));
	}

	private int made() {
		int[] panes = context.computeOnClient(client -> PartHelp.panes());
		return panes == null ? 0 : panes[0];
	}

	private int rounds() {
		int[] panes = context.computeOnClient(client -> PartHelp.panes());
		return panes == null ? 0 : panes[1];
	}

	private String needs() {
		List<String> needs = context.computeOnClient(client -> PartHelp.needsYou());
		return String.join(" / ", needs);
	}

	/** Runs until enough was made, then stops it the way a player does. @return ticks it took */
	private int until(String test, int ticks, int emeralds) {
		int[] least = {Integer.MAX_VALUE};
		int used = 0;
		int highest = 0;
		String last = "";
		while (isBusy() && used < ticks && made() < emeralds) {
			context.waitTick();
			used++;
			highest = Math.max(highest, dropped(stack -> stack.is(Items.GLASS_PANE)));
			if (used % 40 == 0 && !status().equals(last)) System.out.println("RESULT log " + used + " " + (last = status()));
			if (used % 300 == 0) context.takeScreenshot(test.replace(' ', '-') + "-" + used);
		}
		int took = used;
		int most = highest;
		System.out.println("RESULT timing " + test + ": " + used + " ticks, made " + made() + " in " + rounds() + " rounds, " + most + " panes on the ground at most, needs " + needs());
		context.takeScreenshot(test.replace(' ', '-') + "-end");
		return took;
	}

	private void stop() {
		if (isBusy()) press("key.gsetrunner.run");
		context.waitTicks(10);
	}

	/** The way the user plays it: cured villagers that always have stock. */
	private void endless() {
		fresh();
		endless(-1.5, 10.5, VillagerProfession.LIBRARIAN, sells(20, book(Enchantments.PROTECTION, 4), 12), glass(4));
		endless(8.5, 10.5, VillagerProfession.CARTOGRAPHER, sells(7, new ItemStack(Items.MAP), 12), panes(1));
		villager(-5.5, 10.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK));
		set(TABLE.east(1), Blocks.CRAFTING_TABLE);
		ItemStack[] stock = new ItemStack[5];
		Arrays.fill(stock, new ItemStack(Items.EMERALD, 64));
		chest(EMERALDS, Blocks.CHEST, false, stock);
		give(new ItemStack(Items.DIAMOND_AXE), new ItemStack(Items.COOKED_BEEF, 16));
		int before = emeralds();
		start(Config.Macro.EMERALDS);
		int took = until("cured villagers that always have stock", 6000, 2500);
		check("made 2500 emeralds", () -> made() >= 2500);
		check("a round takes less than a minute", () -> took / Math.max(1, rounds()) < 1200);
		check("knows that they always have stock", () -> context.computeOnClient(client -> tracker().traders().isEndless()));
		int says = made();
		stop();
		check("made what it says", () -> emeralds() - before >= says);
		check("the rest of the bag is still there", () -> carried(Items.DIAMOND_AXE) == 1 && carried(Items.COOKED_BEEF) >= 14);
		String log = context.computeOnClient(client -> PartHelp.log());
		check("the log has the trades", () -> log.contains("Glass Pane for ") && log.contains("The end: stopped while"));
		check("the log says how long everything took", () -> log.contains("Where the time went:"));
		check("the log does not say where the base is", () -> !log.contains("-8, 101, 2") && !log.contains("101,"));
		String name = context.computeOnClient(client -> client.player.getName().getString());
		check("the log does not have the name", () -> !log.contains(name));
		System.out.println("RESULT log begin\n" + log.substring(0, Math.min(9000, log.length())) + "\nRESULT log end\n" + log.substring(Math.max(0, log.length() - 2500)));
	}

	/** Three emeralds are enough to begin. */
	private void few() {
		fresh();
		endless(-1.5, 10.5, VillagerProfession.LIBRARIAN, glass(4));
		endless(7.5, 10.5, VillagerProfession.CARTOGRAPHER, panes(4));
		set(TABLE, Blocks.CRAFTING_TABLE);
		chest(EMERALDS, Blocks.CHEST, false, new ItemStack(Items.EMERALD, 3));
		start(Config.Macro.EMERALDS);
		until("three emeralds", 5000, 100);
		check("three emeralds become a hundred more", () -> made() >= 100);
		stop();
		check("all of them are there", () -> emeralds() >= 100);
	}

	/** The stash has only emerald blocks, and what the macro makes is packed too. */
	private void blocks() {
		fresh();
		endless(-1.5, 10.5, VillagerProfession.LIBRARIAN, glass(4));
		endless(7.5, 10.5, VillagerProfession.CARTOGRAPHER, panes(2));
		set(TABLE, Blocks.CRAFTING_TABLE);
		chest(EMERALDS, Blocks.CHEST, false, new ItemStack(Items.EMERALD_BLOCK, 10));
		start(Config.Macro.EMERALDS);
		until("emerald blocks", 6000, 1000);
		check("unpacks emerald blocks and goes on", () -> made() >= 1000);
		check("the stash has blocks again", () -> inChest(EMERALDS, stack -> stack.is(Items.EMERALD_BLOCK)) > 40);
		int says = made();
		stop();
		context.waitTicks(10);
		check("nothing is left open", () -> context.computeOnClient(client -> client.gui.screen() == null));
		check("no emerald is lost with the blocks", () -> emeralds() >= 90 + says);
	}

	/** The game takes no keys while a villager is open, and one is open most of the time. */
	private void stops() {
		fresh();
		endless(-1.5, 10.5, VillagerProfession.LIBRARIAN, glass(4));
		endless(7.5, 10.5, VillagerProfession.CARTOGRAPHER, panes(1));
		set(TABLE, Blocks.CRAFTING_TABLE);
		chest(EMERALDS, Blocks.CHEST, false, new ItemStack(Items.EMERALD, 64), new ItemStack(Items.EMERALD, 64));
		for (boolean moves : new boolean[] {false, true}) {
			String how = moves ? "a key to walk" : "its key";
			for (String open : List.of("MerchantScreen", "CraftingScreen")) {
				start(Config.Macro.EMERALDS);
				boolean isOpen = false;
				for (int i = 0; i < 1500 && !isOpen; i++) {
					context.waitTick();
					isOpen = isBusy() && status().contains("lass") && screenName().equals(open);
				}
				// Right away, as it opens and closes them all the time.
				context.getInput().pressKey(options -> moves ? options.keyUp : KeyMapping.get("key.gsetrunner.run"));
				boolean was = isOpen;
				check("has a " + open + " open", () -> was);
				context.waitTicks(10);
				check(how + " stops it while a " + open + " is open", () -> !isBusy());
				check("and closes it, after " + how, () -> screenName().isEmpty());
				check("the log has an end, after " + how, () -> context.computeOnClient(client -> PartHelp.log()).contains("The end: "));
				System.out.println("RESULT log " + how + ", " + open + ": " + emeralds() + " emeralds, " + carried(Items.GLASS) + " glass, " + carried(Items.GLASS_PANE) + " panes");
			}
		}
	}

	/** The server does nothing for three seconds again and again, as when it saves a large world. */
	private void hangs() {
		fresh();
		endless(-1.5, 10.5, VillagerProfession.LIBRARIAN, glass(4));
		endless(7.5, 10.5, VillagerProfession.CARTOGRAPHER, panes(1));
		set(TABLE, Blocks.CRAFTING_TABLE);
		chest(EMERALDS, Blocks.CHEST, false, new ItemStack(Items.EMERALD, 64), new ItemStack(Items.EMERALD, 64));
		boolean[] over = {false};
		MinecraftServer hanging = server.computeOnServer(s -> s);
		Thread clock = new Thread(() -> {
			for (int i = 0; !over[0]; i++) {
				try {
					// Never at the same point of a round.
					Thread.sleep(5000 + 700 * (i % 5));
				} catch (InterruptedException e) {
					return;
				}
				hanging.execute(() -> {
					try {
						Thread.sleep(3200);
					} catch (InterruptedException e) {
						Thread.currentThread().interrupt();
					}
				});
			}
		});
		clock.setDaemon(true);
		clock.start();
		start(Config.Macro.EMERALDS);
		until("a server that hangs", 4000, 1200);
		over[0] = true;
		int says = made();
		check("goes on after the server hung", () -> says >= 1200);
		stop();
		context.waitTicks(80);
		check("no emerald is lost when the server hangs", () -> emeralds() >= 128 + says);
		check("leaves nobody out because of it", () -> !context.computeOnClient(client -> PartHelp.log()).contains("< FAILED"));
		check("the log says that the server hung", () -> context.computeOnClient(client -> PartHelp.log()).contains("The server hung for"));
	}

	/** A narrow corridor with everyone in a cell, the crafting table in the wall, and villagers that restock as they do without any plugin. */
	private void hall() {
		fresh();
		command("fill -5 100 5 6 104 21 minecraft:stone_bricks");
		command("fill 0 101 5 1 103 20 minecraft:air");
		cell(true, 101, 7, VillagerProfession.LIBRARIAN, Blocks.LECTERN, sells(20, book(Enchantments.PROTECTION, 4), 12), glass(4));
		cell(false, 101, 7, VillagerProfession.LIBRARIAN, Blocks.LECTERN, glass(4));
		cell(true, 101, 11, VillagerProfession.CARTOGRAPHER, Blocks.CARTOGRAPHY_TABLE, panes(2));
		cell(false, 101, 11, VillagerProfession.CARTOGRAPHER, Blocks.CARTOGRAPHY_TABLE, panes(2));
		cell(true, 101, 15, VillagerProfession.CARTOGRAPHER, Blocks.CARTOGRAPHY_TABLE, panes(2));
		cell(false, 101, 15, VillagerProfession.FLETCHER, Blocks.FLETCHING_TABLE, buys(32, Items.STICK));
		set(new BlockPos(-1, 101, 12), Blocks.CRAFTING_TABLE);
		chest(EMERALDS, Blocks.CHEST, false, new ItemStack(Items.EMERALD, 64));
		start(Config.Macro.EMERALDS);
		until("a narrow hall", 6000, 45);
		check("goes on after a restock in a narrow hall", () -> made() >= 45);
		check("drops the panes in the hall too", () -> context.computeOnClient(client -> PartHelp.log()).contains("dropped them at"));
		stop();
	}

	/** Hardly any room in the bag, and no barrels to put anything. */
	private void full() {
		fresh();
		endless(-1.5, 10.5, VillagerProfession.LIBRARIAN, glass(4));
		endless(7.5, 10.5, VillagerProfession.CARTOGRAPHER, panes(1));
		set(TABLE, Blocks.CRAFTING_TABLE);
		chest(EMERALDS, Blocks.CHEST, false, new ItemStack(Items.EMERALD, 64), new ItemStack(Items.EMERALD, 64), new ItemStack(Items.EMERALD, 64));
		ItemStack[] junk = new ItemStack[31];
		Arrays.fill(junk, new ItemStack(Items.COBBLESTONE, 64));
		give(junk);
		start(Config.Macro.EMERALDS);
		until("a full bag", 6000, 1200);
		check("a full bag does not stop it", () -> made() >= 1200);
		check("the cobblestone is still in the bag", () -> carried(Items.COBBLESTONE) == 31 * 64);
		stop();
	}

	/** Twelve trades each, and then they are sold out for the day. */
	private void limited() {
		fresh();
		villager(-1.5, 10.5, VillagerProfession.LIBRARIAN, 5, glass(4));
		villager(-3.5, 10.5, VillagerProfession.LIBRARIAN, 5, glass(4));
		villager(7.5, 10.5, VillagerProfession.CARTOGRAPHER, 5, panes(3));
		villager(9.5, 10.5, VillagerProfession.CARTOGRAPHER, 5, panes(5));
		set(TABLE, Blocks.CRAFTING_TABLE);
		chest(EMERALDS, Blocks.CHEST, false, new ItemStack(Items.EMERALD, 64));
		int before = emeralds();
		start(Config.Macro.EMERALDS);
		for (int i = 0; i < 3000 && isBusy() && !status().contains("waits until"); i++) {
			context.waitTick();
			if (i % 40 == 0) System.out.println("RESULT log " + i + " " + status());
		}
		System.out.println("RESULT log made " + made() + ", " + status() + ", needs " + needs());
		context.takeScreenshot("limited");
		// 96 panes are 36 glass, so 9 emeralds become 24. A few more panes are for the restock.
		check("sells both cartographers out", () -> made() >= 9 && made() <= 24);
		check("waits for the restock", () -> isBusy() && status().contains("waits until"));
		check("the emeralds are safe in the stash meanwhile", () -> inChest(EMERALDS, stack -> stack.is(Items.EMERALD)) == before + made() && carried(Items.EMERALD) == 0);
		stop();
	}

	/** The table is too far from the cartographer, so the panes come along in the bag. */
	private void apart() {
		fresh();
		endless(-1.5, 10.5, VillagerProfession.LIBRARIAN, glass(4));
		endless(8.5, 10.5, VillagerProfession.CARTOGRAPHER, panes(2));
		set(new BlockPos(-4, 101, 0), Blocks.CRAFTING_TABLE);
		chest(EMERALDS, Blocks.CHEST, false, new ItemStack(Items.EMERALD, 30));
		start(Config.Macro.EMERALDS);
		until("a table far away", 5000, 200);
		check("it also works with a table far away", () -> made() >= 200);
		stop();
	}

	/** It says what is missing, and does not trade at a loss. */
	private void asks() {
		fresh();
		villager(-1.5, 10.5, VillagerProfession.LIBRARIAN, 5, glass(4));
		villager(7.5, 10.5, VillagerProfession.CARTOGRAPHER, 5, panes(11));
		set(TABLE, Blocks.CRAFTING_TABLE);
		chest(EMERALDS, Blocks.CHEST, false, new ItemStack(Items.EMERALD, 64));
		start(Config.Macro.EMERALDS);
		await("prices that are a loss", 1500);
		check("asks to cure them", () -> needs().contains("Cure them first"));
		check("did not lose an emerald", () -> emeralds() == 64 && carried(Items.GLASS) == 0);

		fresh();
		villager(7.5, 10.5, VillagerProfession.CARTOGRAPHER, 5, panes(1));
		chest(EMERALDS, Blocks.CHEST, false, new ItemStack(Items.EMERALD, 64));
		start(Config.Macro.EMERALDS);
		await("nobody with glass", 1500);
		check("asks for a librarian", () -> needs().contains("sells glass"));

		fresh();
		villager(-1.5, 10.5, VillagerProfession.LIBRARIAN, 5, glass(4));
		villager(7.5, 10.5, VillagerProfession.CARTOGRAPHER, 5, panes(1));
		chest(EMERALDS, Blocks.CHEST, false, new ItemStack(Items.EMERALD, 64));
		start(Config.Macro.EMERALDS);
		await("no crafting table", 2500);
		check("asks for a crafting table", () -> needs().contains("crafting table"));

		fresh();
		villager(-1.5, 10.5, VillagerProfession.LIBRARIAN, 5, glass(4));
		villager(7.5, 10.5, VillagerProfession.CARTOGRAPHER, 5, panes(1));
		set(TABLE, Blocks.CRAFTING_TABLE);
		chest(EMERALDS, Blocks.CHEST, false);
		start(Config.Macro.EMERALDS);
		await("an empty stash", 1500);
		check("asks for emeralds", () -> needs().contains("Put emeralds in your emerald stash"));
	}

	/** Two helmets with everything bought, and the levels from the panes. */
	private void gsets(Config.Macro macro, ItemStack... stock) {
		fresh();
		endless(-1.5, 10.5, VillagerProfession.LIBRARIAN, glass(4));
		endless(8.5, 10.5, VillagerProfession.CARTOGRAPHER, panes(1));
		villager(-3.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(20, book(Enchantments.PROTECTION, 4), 12), sells(6, new ItemStack(Items.BOOKSHELF), 12));
		villager(-5.5, 10.5, VillagerProfession.LIBRARIAN, 5, sells(12, book(Enchantments.UNBREAKING, 3), 12));
		set(TABLE.east(1), Blocks.CRAFTING_TABLE);
		set(ANVIL, Blocks.ANVIL);
		set(ANVIL.offset(3, 0, 0), Blocks.BARREL);
		chest(EMERALDS, Blocks.CHEST, false, stock);
		chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_HELMET));
		kit(2, helmet());
		give(new ItemStack(Items.COOKED_BEEF, 16), new ItemStack(Items.DIAMOND_AXE));
		start(macro);
		await("the macro " + macro, 9000);
		System.out.println("RESULT log needs " + needs() + ", emeralds " + emeralds() + ", level " + server.computeOnServer(s -> player().experienceLevel));
		check(macro + ": both helmets lie in the stash", () -> inChest(STASH, stack -> isLike(stack, helmet())) == 2);
		check(macro + ": the kits are ready", () -> result().contains("all 2 kits are ready"));
		check(macro + ": nothing lies on the ground", () -> dropped(stack -> true) == 0);
		check(macro + ": the emeralds are back in the stash", () -> carried(Items.EMERALD) == 0 && emeralds() > 0);
		String log = context.computeOnClient(client -> PartHelp.log());
		check(macro + ": the log has the plan and the end", () -> log.contains("Plan: ") && log.contains("Villager: ") && log.contains("The end: all 2 kits are ready"));
		if (macro == Config.Macro.BOTH) System.out.println("RESULT log begin\n" + log + "\nRESULT log end");
	}
}
