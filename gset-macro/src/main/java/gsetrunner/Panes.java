package gsetrunner;

import gsetrunner.Barter.Deal;
import gsetrunner.Sellers.Seller;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import kittracker.plan.Price;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/**
 * Makes more emeralds out of emeralds. A round buys glass from librarians, makes panes of it at the crafting table next to a
 * cartographer, drops them at the player's feet and sells them right there, while they come back into the bag. Before every
 * step it looks at what is in the bag and on the ground, so that it can go on anywhere.
 */
final class Panes {
	/** Two stacks, so that never much is at stake. */
	static final int MOST_EMERALDS = 128;

	private static final String STAGE = "Glass panes";
	private static final double PANES_PER_GLASS = (double) PaneMaker.PANES / PaneMaker.GLASS;
	private static final double SAME = 1e-6;
	private static final int GLASS_PER_SLOT = 64;
	/** The least room for a round, and what is worth making room for. */
	private static final int LEAST_FREE = 3;
	private static final int GOOD_FREE = 10;
	private static final int TABLE_RANGE = 5;
	private static final int TABLE_HEIGHT = 3;
	private static final int FAR_TABLE_RANGE = 24;
	private static final int FAR_TABLE_HEIGHT = 6;
	/** A stack, which is more emeralds than fit in half a bag. */
	private static final int MOST_BLOCKS = 64;
	private static final double AT_THE_PANES = 6;
	private static final int STASH_RANGE = 8;
	/** So many more than two stacks may stay in the bag for the next round. */
	private static final int LEAST_SURPLUS = 64;
	private static final int FRUITLESS = 3;

	private final Run run;
	private final Minecraft client = Minecraft.getInstance();
	final Pile pile = new Pile();
	/** The cartographer that is in reach from where the panes lie, or null. */
	private UUID beside;
	/** Whether emeralds were brought for this round. */
	private boolean supplied;
	/** Whether the round has begun, so that glass and panes in the bag are for it. */
	private boolean begun;
	private int made;
	/** The same after the last whole round. In between everything is glass and panes. */
	private int shown;
	private int rounds;
	/** Emeralds that went into glass in this round. */
	private int invested;
	private boolean stashFull;
	/** Whether the last trade ended because nothing more fitted in the bag. */
	private boolean crowded;
	/** How often in a row somebody did not trade at all, although it looked as if they would. */
	private final Map<UUID, Integer> fruitless = new HashMap<>();
	/** Whether XP of the last trades may still fly around. */
	private boolean orbs;
	/** Whether emerald blocks were brought for this round. */
	private boolean broughtBlocks;

	Panes(Run run) {
		this.run = run;
	}

	/** Emeralds that came back on top of those that were spent. */
	int made() {
		return made;
	}

	/** The same without the emeralds that are glass and panes right now. */
	int shown() {
		return Math.max(shown, made);
	}

	int rounds() {
		return rounds;
	}

	/** Emeralds that one emerald turns into with the best prices here, or 0 as long as nobody knows. */
	static double factor(Sellers sellers) {
		List<Seller> glass = sellers.trading(Items.EMERALD, Items.GLASS);
		List<Seller> buyers = sellers.trading(Items.GLASS_PANE, Items.EMERALD);
		return glass.isEmpty() || buyers.isEmpty() ? 0 : PANES_PER_GLASS / glass.getFirst().price() / buyers.getFirst().price();
	}

	private int emeralds() {
		return run.emeraldsCarried();
	}

	private int glass() {
		return run.goods().carried(PaneMaker::isGlass);
	}

	private int panes() {
		return run.goods().carried(Pile::isPane);
	}

	/** Whether glass or panes of a round still have to be turned into emeralds. */
	boolean isUnfinished() {
		pile.lookAround();
		return pile.count() > 0 || begun && (glass() >= PaneMaker.GLASS || panes() > 0);
	}

	/** The chests with emeralds at the emerald stash, that one first. */
	private List<BlockPos> stash() {
		BlockPos main = run.pos(Spot.EMERALDS);
		if (main == null) return run.goods().chestsWith(Take::isEmerald);
		return Stream.concat(Stream.of(main), run.goods().chestsWith(Take::isEmerald).stream().filter(chest -> !chest.equals(main) && chest.closerThan(main, STASH_RANGE))).toList();
	}

	/** Emeralds in the stash, also those in blocks. */
	int stored() {
		return loose() + Pack.EACH * blocks();
	}

	private int loose() {
		return run.goods().stored(Take::isEmerald, this::isStash);
	}

	private int blocks() {
		return run.goods().stored(Take::isBlock, this::isStash);
	}

	private boolean isStash(BlockPos chest) {
		BlockPos main = run.pos(Spot.EMERALDS);
		return main == null || chest.closerThan(main, STASH_RANGE);
	}

	/** Emeralds in blocks, in the bag and in the stash. */
	int packed() {
		return Pack.EACH * (run.goods().carried(Take::isBlock) + blocks());
	}

	/** Turns emerald blocks into so many emeralds, as far as there are any. @return whether that is on the way */
	boolean unpack(int emeralds) {
		int wanted = Math.min(MOST_BLOCKS, Math.ceilDiv(emeralds, Pack.EACH));
		int carried = run.goods().carried(Take::isBlock);
		if (emeralds <= 0 || carried + blocks() == 0 || run.isBlocked("unpack")) return false;
		if (carried < wanted && blocks() > 0 && run.fetch("Emeralds", List.of(run.goods().want("minecraft:emerald_block", Math.min(wanted, carried + blocks()))), 0)) return true;
		if (carried == 0) return false;
		run.start("Emeralds", "unpack", new Unpack());
		return true;
	}

	/** Packs what is not needed for the next round. */
	private boolean pack(List<Seller> buyers) {
		if (run.macro() != Config.Macro.EMERALDS || !run.settings().packEmeralds || emeralds() - MOST_EMERALDS < LEAST_SURPLUS || run.isBlocked("pack")) return false;
		BlockPos table = table(buyers);
		if (table == null) return false;
		run.start(STAGE, "pack", new Pack(table, MOST_EMERALDS));
		return true;
	}

	/**
	 * Does the next step of a round, or begins one.
	 *
	 * @param xp whether it is only for the XP, with gear in the bag that has to stay there
	 * @return whether something is on the way
	 */
	boolean next(boolean xp) {
		pile.lookAround();
		List<Seller> glassSellers = run.sellers().trading(Items.EMERALD, Items.GLASS);
		List<Seller> buyers = run.sellers().trading(Items.GLASS_PANE, Items.EMERALD);
		if (glassSellers.isEmpty()) run.needs("No librarian here sells glass. Trade with one until it is a journeyman");
		if (buyers.isEmpty()) run.needs("No cartographer here buys glass panes. Trade with one until it is an apprentice");
		if (buyers.isEmpty() || glassSellers.isEmpty() && !isUnfinished()) return false;
		double glassPrice = glassSellers.stream().filter(run.sellers()::isOpen).mapToDouble(Seller::price).min().orElse(glassSellers.isEmpty() ? 0.25 : glassSellers.getFirst().price());
		// For more panes than this an emerald brings less than it costs.
		double dearest = Math.ceil(PANES_PER_GLASS / glassPrice - SAME) - 1;
		List<Seller> worth = buyers.stream().filter(buyer -> buyer.price() <= dearest + SAME).toList();
		List<Seller> open = worth.stream().filter(run.sellers()::isOpen).toList();
		if (worth.isEmpty()) {
			if (buyers.stream().noneMatch(buyer -> best(buyer) <= dearest + SAME)) {
				run.needs("Your cartographers want " + Math.round(buyers.getFirst().price()) + " panes for an emerald, and an emerald buys the glass for " + (int) (PANES_PER_GLASS / glassPrice) + ". Cure them first, then click Index again on the Villagers page");
				return false;
			}
			waitForLess(buyers);
		}
		if (crowded) {
			crowded = false;
			if (bank(0) || !xp && run.stow()) return true;
		}
		if (sell(open, worth, buyers, dearest)) return true;
		if (orbs && run.wantsXp()) {
			orbs = false;
			run.start(STAGE, "take xp", new Soak());
			return true;
		}
		if (open.isEmpty()) return false;
		if (panes() == 0 && glass() < PaneMaker.GLASS && pack(open)) return true;
		return buyGlass(glassSellers, open, xp) || craft(open);
	}

	/** Used up or not, everyone who sold something restocks, and may ask for less after that. */
	private void waitForLess(List<Seller> buyers) {
		buyers.stream().filter(buyer -> buyer.offer().uses() > 0).mapToInt(buyer -> buyer.trader().restocksIn()).filter(in -> in > 0).min().ifPresent(in -> run.waitFor(in + 20, "the cartographers take fewer panes for an emerald again"));
	}

	/** What this trade costs when nobody has used it for a while. */
	private static double best(Seller seller) {
		Price price = seller.offer().price();
		return (double) new Price(price.base(), Math.min(0, price.demand()), price.multiplier(), price.special(), price.most()).now() / seller.offer().gives().getCount();
	}

	// Selling

	private boolean sell(List<Seller> open, List<Seller> worth, List<Seller> all, double dearest) {
		int lying = pile.count();
		int panes = panes();
		if (lying + panes == 0) {
			beside = null;
			return false;
		}
		// Those who can be clicked from where the panes lie, then the cheapest and the nearest.
		Seller buyer = open.stream().filter(seller -> panes + lying >= seller.price()).min(Comparator.comparing((Seller seller) -> lying == 0 || !seller.trader().id.equals(beside))
				.thenComparingDouble(Seller::price).thenComparingDouble(seller -> seller.pos().distToCenterSqr(client.player.position()))).orElse(null);
		if (buyer == null) {
			if (lying > 0 && collect()) return true;
			if (panes >= all.getFirst().price() && nudge(all, dearest)) return true;
			if (open.isEmpty() && !worth.isEmpty()) run.waitForRestock(worth, "the cartographers buy panes again");
			return false;
		}
		boolean besidePanes = lying > 0 && pile.spot().closerToCenterThan(client.player.position(), AT_THE_PANES);
		if (lying > 0 && !(besidePanes && buyer.trader().id.equals(beside) && (pile.isInReach() || panes >= buyer.price())) && collect()) return true;
		trade(buyer, "sells glass panes to " + buyer.who(), new Deal(Items.GLASS_PANE, Items.EMERALD, dearest, Integer.MAX_VALUE));
		return true;
	}

	/**
	 * A villager that sold out asks for more, and only does so less after a restock in which little was traded. It restocks
	 * only when something was. So one trade at the high price brings the low one back.
	 */
	private boolean nudge(List<Seller> all, double dearest) {
		for (Seller seller : all) {
			if (seller.price() <= dearest + SAME || seller.offer().uses() > 0 || seller.offer().price().demand() <= 0 || best(seller) > dearest || !run.sellers().isOpen(seller) || panes() < seller.price()) continue;
			trade(seller, "sells one emerald's worth of panes to " + seller.who() + ", so that it asks for less after the next restock", new Deal(Items.GLASS_PANE, Items.EMERALD, seller.price(), 1));
			return true;
		}
		return false;
	}

	private void trade(Seller seller, String doing, Deal deal) {
		int before = emeralds();
		Barter barter = new Barter(seller, doing, deal);
		run.start(STAGE, "visit " + seller.trader().id, barter, outcome -> {
			// The server has just said how many there really are.
			int more = emeralds() - before;
			made += more;
			if (deal.pays() == Items.EMERALD) invested += Math.max(0, -more);
			crowded = barter.isFull();
			// Those of the librarian come along on the way to the crafting table.
			orbs |= barter.traded() > 0 && deal.pays() == Items.GLASS_PANE;
			if (barter.traded() > 0) fruitless.remove(seller.trader().id);
			if (!outcome.good()) run.leaveOut(seller.trader().id, outcome.result());
			else if (barter.traded() == 0 && !crowded && fruitless.merge(seller.trader().id, 1, Integer::sum) >= FRUITLESS) run.leaveOut(seller.trader().id, seller.who() + " does not trade, although the prices look right");
			run.log("Emeralds in the bag: " + before + " before, " + emeralds() + " now. " + (made < 0 ? made + " so far, with glass and panes still to be sold" : "+" + made + " so far"));
		});
	}

	/** Gets the panes from the ground into the bag. */
	private boolean collect() {
		if (run.isBlocked("collect panes")) return false;
		boolean room = run.free() > 0 || run.goods().carried(stack -> Pile.isPane(stack) && stack.getCount() < stack.getMaxStackSize()) > 0;
		if (!room) return bank(0) || run.putAway();
		run.start(STAGE, "collect panes", new Sweep(pile.spot()));
		return true;
	}

	// The emerald stash

	/** Puts the emeralds in the stash, and keeps so many in the bag. */
	boolean bank(int keep) {
		BlockPos main = run.pos(Spot.EMERALDS);
		if (main == null || stashFull || run.isBlocked("store emeralds")) return false;
		int blocks = run.goods().carried(Take::isBlock);
		if (blocks == 0 && (emeralds() <= keep || keep > 0 && emeralds() < keep + LEAST_SURPLUS)) return false;
		int before = blocks + emeralds();
		boolean both = blocks > 0 && keep == 0;
		Predicate<ItemStack> what = both ? stack -> Take.isBlock(stack) || Take.isEmerald(stack) : blocks > 0 ? Take::isBlock : Take::isEmerald;
		run.start("Storage", "store emeralds", new Store(main, Spot.EMERALDS.name, what, blocks > 0 ? 0 : keep), outcome -> {
			stashFull = !outcome.good() && outcome.result().endsWith("full") || run.goods().carried(Take::isBlock) + emeralds() >= before;
			if (stashFull) run.needs("Your emerald stash is full. Place another chest next to it");
		});
		return true;
	}

	boolean isStashFull() {
		return stashFull;
	}

	// Glass

	/** How many panes these take before they are sold out. */
	private double capacity(List<Seller> open) {
		if (run.isEndless()) return Double.MAX_VALUE;
		// A few more for the one trade that brings the price down again.
		return open.stream().mapToDouble(seller -> (seller.offer().maxUses() - seller.offer().uses()) * seller.price() + PaneMaker.PANES).sum();
	}

	private boolean buyGlass(List<Seller> all, List<Seller> buyers, boolean xp) {
		// More glass than this would only lie around until the next restock.
		double wanted = capacity(buyers) / PANES_PER_GLASS - glass();
		if (wanted < 1) return false;
		double lowest = buyers.getFirst().price();
		// With this price the round still pays off.
		List<Seller> open = all.stream().filter(seller -> run.sellers().isOpen(seller) && PANES_PER_GLASS / seller.price() > lowest + SAME).toList();
		if (open.isEmpty()) {
			if (glass() < PaneMaker.GLASS) run.waitForRestock(all, "the librarians sell glass again");
			return false;
		}
		int free = run.free();
		if (!begun || glass() < PaneMaker.GLASS) {
			if (free < (xp ? LEAST_FREE : GOOD_FREE) && !xp && run.stow()) return true;
			if (free < LEAST_FREE) {
				if (!xp && run.putAway()) return true;
				run.needs("Your bag is too full for glass. Empty it a little");
				return false;
			}
			if (bank(MOST_EMERALDS)) return true;
			int most = Math.min(MOST_EMERALDS, (free - 1) * (int) (GLASS_PER_SLOT * open.getFirst().price()));
			int blocks = (most - emeralds() - loose()) / Pack.EACH;
			if (!broughtBlocks && blocks > 0 && packed() > 0) {
				broughtBlocks = true;
				if (unpack(blocks * Pack.EACH)) return true;
			}
			if (broughtBlocks && run.goods().carried(Take::isBlock) > 0 && !run.isBlocked("unpack")) {
				run.start(STAGE, "unpack", new Unpack());
				return true;
			}
			if (!supplied && emeralds() < most && loose() > 0 && !run.isBlocked("take emeralds")) {
				supplied = true;
				run.start(STAGE, "take emeralds", new Take(stash(), most));
				return true;
			}
		}
		Seller seller = open.getFirst();
		if (emeralds() < seller.offer().cost().getCount()) {
			if (glass() < PaneMaker.GLASS) run.needs("Put emeralds in your emerald stash. " + seller.offer().cost().getCount() + " is enough to begin");
			supplied = broughtBlocks = false;
			return false;
		}
		// Glass that does not fit is left for the next round.
		if (free == 0 || run.isBlocked("visit " + seller.trader().id)) return false;
		if (!begun || glass() < PaneMaker.GLASS) {
			rounds++;
			shown = made;
			invested = 0;
		}
		int most = (int) Math.min(Math.ceil(wanted / seller.offer().gives().getCount()), Math.floor((double) (MOST_EMERALDS - invested) / seller.offer().cost().getCount()));
		if (most < 1) return false;
		begun = true;
		trade(seller, "buys glass from " + seller.who(), new Deal(Items.EMERALD, Items.GLASS, seller.price(), most));
		return true;
	}

	/** @param buyers who take the panes now, best one first */
	private boolean craft(List<Seller> buyers) {
		if (glass() < PaneMaker.GLASS || run.isBlocked("make panes")) return false;
		begun = true;
		BlockPos table = table(buyers);
		if (table == null) {
			run.needs("Place a crafting table next to your cartographer");
			return false;
		}
		// Who can probably be clicked from there too.
		UUID id = run.settings().dropPanes ? buyers.stream().filter(buyer -> isBeside(table, buyer)).findFirst().map(buyer -> buyer.trader().id).orElse(null) : null;
		PaneMaker maker = new PaneMaker(table, id);
		run.start(STAGE, "make panes", maker, outcome -> {
			supplied = broughtBlocks = false;
			if (maker.spot() == null) return;
			pile.dropped(maker.spot());
			beside = id;
		});
		return true;
	}

	private static boolean isBeside(BlockPos table, Seller buyer) {
		return Math.abs(table.getX() - buyer.pos().getX()) <= TABLE_RANGE && Math.abs(table.getZ() - buyer.pos().getZ()) <= TABLE_RANGE && Math.abs(table.getY() - buyer.pos().getY()) <= TABLE_HEIGHT;
	}

	/** Next to the best of these, or the nearest one anywhere around, or null. */
	private BlockPos table(List<Seller> buyers) {
		for (int range : new int[] {TABLE_RANGE, FAR_TABLE_RANGE}) {
			for (Seller buyer : buyers) {
				BlockPos table = client.level.isLoaded(buyer.pos()) ? tableNear(buyer.pos(), range, range == TABLE_RANGE ? TABLE_HEIGHT : FAR_TABLE_HEIGHT) : null;
				if (table != null) return table;
			}
		}
		return run.findTable();
	}

	private BlockPos tableNear(BlockPos middle, int range, int height) {
		return BlockPos.betweenClosedStream(middle.offset(-range, -height, -range), middle.offset(range, height, range))
				.filter(pos -> client.level.getBlockState(pos).is(Blocks.CRAFTING_TABLE)).map(BlockPos::immutable).min(Comparator.comparingDouble(middle::distSqr)).orElse(null);
	}
}
