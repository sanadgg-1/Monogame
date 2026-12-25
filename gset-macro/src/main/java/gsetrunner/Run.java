package gsetrunner;

import grindworker.Field;
import grindworker.Hands;
import grindworker.Job;
import grindworker.Lumberjack;
import gsetrunner.Goods.Want;
import gsetrunner.Sellers.Seller;
import gsetrunner.Workbench.Station;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import kitautopilot.Autopilot;
import kitautopilot.Autopilot.Part;
import kittracker.KitTracker;
import kittracker.Things;
import kittracker.Trader;
import kittracker.Tracker;
import kittracker.plan.Anvil;
import kittracker.plan.Gear;
import kittracker.plan.GearPlanner;
import kittracker.plan.Keys;
import kittracker.plan.KitPlan;
import kittracker.plan.Method;
import kittracker.plan.Method.Kind;
import kittracker.plan.Planner.Step;
import kittracker.plan.Stock;
import kittracker.plan.Thing;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;

/**
 * Does one of the three macros. {@link Config.Macro#EMERALDS} goes on with {@link Panes} until somebody stops it. The
 * others work through the plan of Kit Tracker until the kits are done. First it gets to know the villagers and
 * looks at the wood that is there, so that it can tell what the kits take. Then it chops only what is missing, sells
 * sticks, buys books and shelves, crafts, and at the end goes to the XP farm and the anvil. Before every step it
 * looks at what is there now, so it can start and go on anywhere.
 */
final class Run extends Job {
	static final String NAME = "GSET Macro";
	static final String INFESTATION = Keys.potion("minecraft:splash_potion", "minecraft:infested");

	private static final String STICK = "minecraft:stick";
	private static final String BOOKSHELF = "minecraft:bookshelf";
	private static final int STICKS_PER_LOG = 8;
	private static final int STICKS_PER_PLANK = 2;
	private static final int FEWEST_FREE = 12;
	/** With fewer free slots than this it puts things away first. */
	private static final int CROWDED = 4;
	/** So many slots of emeralds may stay in the bag, because the next villager takes them anyway. */
	private static final int EMERALD_SLOTS = 5;
	/** Slots that stay free when it takes things along. */
	private static final int SPARE = 7;
	/** Sticks need a lot of room. */
	private static final int SPARE_FOR_STICKS = 11;
	/** A bag this full of what fits is worth the walk. */
	private static final double LOADED = 0.8;
	/** As long as more wood may come, nobody walks to the fletchers with less than one of them buys. */
	private static final int LEAST_STICKS = 512;
	/** While it has to wait for the trees anyway, a few trades are worth the walk too. */
	private static final int LEAST_TRADES = 4;
	private static final int STACK = 64;
	private static final int TREE_TICKS = 20 * 60 * 8;
	/** It goes back to the trees when so much of them is there again, or as much as is needed. */
	private static final double MOST_GROWN = 0.75;
	private static final int LOGS_PER_TREE = 50;
	/** Big ones have more. When the server fells them all at once, all of it lies there. */
	private static final int MOST_PER_TREE = 85;
	/** Slots for sticks, apples and saplings that come down with the logs. */
	private static final int LITTER = 4;
	private static final int BLOCKED_TICKS = 20 * 60 * 5;
	private static final int SLEEP_TICKS = 20 * 30;
	/** How often it may do the same thing without getting anywhere. */
	private static final int TRIES = 3;
	private static final int LONGEST_REST = 20 * 60;
	/** Two restocks are at most half a day apart, and a day has 20 minutes. */
	private static final int LONGEST_WAIT = 20 * 60 * 45;
	private static final int MOST_CHESTS = 24;
	private static final int CHEST_RANGE = 6;
	private static final double IN_SIGHT = 24;
	private static final int INFESTATION_POTIONS = 3;
	private static final int CALM_TICKS = 20 * 20;
	private static final int BOTTLES = 3;
	private static final double WALK_SPEED = 4.3;
	/** Opening the anvil and turning around. */
	private static final double TRIP_SECONDS = 4;
	private static final double USUAL_XP_RATE = 10;
	private static final int SETTLE_TICKS = 4;
	private static final int LOOK_TICKS = 40;
	/** So long an open screen may keep it from asking the server what is in the bag. */
	private static final int MOST_ASKING = 100;
	private static final String TREES_BACK = "the trees are back";
	/** An anvil rarely breaks before that. */
	private static final int SAFE_USES = 8;
	private static final int ANVIL_IRON = 31;
	/** Dearer books take more emeralds, and more emeralds make the sticks dearer. */
	private static final int PRICE_ROUNDS = 2;
	/** Walking, carrying and trading never take so long at one thing. */
	private static final int LONGEST_STEP = 20 * 60 * 5;
	/** How often it goes back to the villagers it did not get to, as long as nothing else changes. */
	private static final int SECOND_CHANCES = 3;
	/** Emeralds that stay for trading glass panes when XP is still missing. */
	private static final int SEED = 64;
	/** Slots that stay free next to the gear, because XP comes from glass panes. */
	private static final int ROOM_FOR_PANES = 8;
	/** How often the log says where the player is and what they do. */
	private static final int STATE_TICKS = 100;

	private record Blocked(long until, String reason) {}

	private final Config settings;
	private final Map<Spot, Config.Place> places;
	private final Tracker tracker = KitTracker.tracker();
	private final Goods goods;
	private final Workbench workbench;
	private final Depot depot;
	/** Gear and slots that stay with the player. */
	private Own own;
	private Sellers sellers;
	/** The podzol under the trees, once it was in sight. */
	private Field field;

	private Job current;
	private Consumer<Outcome> after;
	/** How the last step went, until the bag is known for certain. */
	private Outcome outcome;
	private final Config.Macro macro;
	/** Whether emeralds or XP come from trading glass panes. */
	private final boolean usesPanes;
	private final Panes panes;
	/** Whether the round with the panes is for XP, while gear for the anvil is in the bag. */
	private boolean paneXp;
	private Journal journal;
	private boolean isOver;
	/** Whether the server still has to say what is really in the bag. */
	private boolean unsure = true;
	private boolean asked;
	private int asking;
	private int emeraldsShown;
	private boolean toldDifference;
	private boolean toldOutOfReach;
	/** When this run began, in milliseconds since 1970. */
	private final long begun = System.currentTimeMillis();
	private String stage = "";
	private String doing = "gets ready";
	private int settle;
	private String lastProgress = "";
	private int stepTicks;
	private long ticks;

	/** Things that did not work, with the reason. They are tried again later. */
	private final Map<String, Blocked> blocked = new HashMap<>();
	/** How often each thing was done since something last changed. */
	private final Map<String, Integer> tries = new HashMap<>();
	private Stock before;
	private long changedAt;
	private int secondChances;
	private final Set<BlockPos> looked = new HashSet<>();
	/** Chests that were empty when they were last opened. Kit Tracker does not remember those. */
	private static final Set<String> EMPTY = new HashSet<>();
	private boolean beenThere;
	private Sums sums;
	/** Emeralds that the villagers will ask for on top of their best prices. */
	private double dearer;
	/** Whether the player has read what the kits take. */
	private boolean toldSums;
	private Pace pace;
	private long treesBackAt;
	/** Whether the last visit to the trees left logs hanging that nobody gets to without blocks to climb on. */
	private boolean tooHigh;
	private double xpRate = USUAL_XP_RATE;
	private final Set<Station> wanted = new LinkedHashSet<>();
	private long calmAt;
	private boolean wantsPotions;
	private boolean askedForPotions;
	/** Whether the gear and books for the anvil were brought since it was last used. */
	private boolean broughtGear;
	/** Whether everything for a piece is there, but the bag has no room for it. */
	private boolean noRoom;
	/** What the player has to do, from the last look at the plan. */
	private final Set<String> needsYou = new LinkedHashSet<>();
	/** The next time that waiting is worth it, and what for. */
	private int waitTicks;
	private String waitReason;

	Run(Config settings, Map<Spot, Config.Place> places) {
		this.settings = settings;
		this.places = Map.copyOf(places);
		macro = settings.macro;
		usesPanes = settings.usesPanes();
		panes = new Panes(this);
		goods = new Goods(tracker, places.values().stream().map(Config.Place::pos).toList());
		List<BlockPos> benches = new ArrayList<>();
		for (Spot spot : List.of(Spot.WORKSHOP, Spot.XP_FARM, Spot.STASH, Spot.VILLAGERS)) if (places.containsKey(spot)) benches.add(places.get(spot).pos());
		workbench = new Workbench(benches);
		List<BlockPos> others = new ArrayList<>();
		for (Spot spot : List.of(Spot.WOOD, Spot.EMERALDS, Spot.STASH)) if (places.containsKey(spot)) others.add(places.get(spot).pos());
		depot = new Depot(places.containsKey(Spot.WORKSHOP) ? places.get(Spot.WORKSHOP).pos() : null, others);
	}

	@Override
	public String name() {
		return NAME;
	}

	@Override
	protected String sender() {
		return NAME;
	}

	/** The panel in the corner says it all. */
	@Override
	protected boolean showsStatus() {
		return !settings.panel;
	}

	@Override
	public String progress() {
		return current == null ? doing : stage.isEmpty() ? current.progress() : stage + ": " + current.progress();
	}

	List<String> needsYou() {
		return List.copyOf(needsYou);
	}

	/** Such as "Wood", or what it waits for. */
	String stage() {
		return stage.isEmpty() ? current instanceof Rest ? "Waiting" : "Getting ready" : stage;
	}

	/** What it is doing right now. */
	String doing() {
		return current == null ? doing : current.progress();
	}

	/** What the kits take, or null as long as that is not known. */
	Sums sums() {
		return sums;
	}

	Pace pace() {
		return pace;
	}

	/** How many villagers were opened, and how many there are. */
	Sellers.Count villagers() {
		return sellers == null ? new Sellers.Count(0, 0) : sellers.count();
	}

	Config.Macro macro() {
		return macro;
	}

	boolean usesPanes() {
		return usesPanes;
	}

	/** What the glass panes brought so far. */
	Panes panes() {
		return panes;
	}

	Config settings() {
		return settings;
	}

	Goods goods() {
		return goods;
	}

	Sellers sellers() {
		return sellers;
	}

	int free() {
		return hands.freeSlots();
	}

	/** Whether villagers restock as often as they like here. */
	boolean isEndless() {
		return tracker.traders().isEndless();
	}

	BlockPos findTable() {
		return workbench.find(Station.CRAFTING_TABLE);
	}

	/** Tells the player what they have to do. */
	void needs(String line) {
		needsYou.add(line);
	}

	void log(String line) {
		if (journal != null) journal.note(line);
	}

	/** Whether the kits still take XP. */
	boolean wantsXp() {
		return macro != Config.Macro.EMERALDS && xpMissing(tracker.plan()) > 0;
	}

	private static double xpMissing(KitPlan plan) {
		return plan.steps().stream().filter(step -> step.output().equals(Keys.XP)).mapToDouble(Step::missing).sum();
	}

	/** Where the player showed it, or null. */
	BlockPos pos(Spot spot) {
		return places.containsKey(spot) ? places.get(spot).pos() : null;
	}

	/** What the player has to do before it can start, or null. */
	String whyNot() {
		boolean makesKits = macro != Config.Macro.EMERALDS;
		if (makesKits && tracker.kit().contents().isEmpty()) return "put a kit together first, in the Kit tab";
		if (!places.containsKey(Spot.VILLAGERS)) return "show me your villagers first: stand in the middle of them and click Villagers on the Places page";
		if (usesPanes && !places.containsKey(Spot.EMERALDS)) return "show me your emerald stash first: look at the chest and click Emerald stash on the Places page" + (macro == Config.Macro.BOTH ? ". Or pick trees on the Emeralds page" : "");
		if (makesKits && !Autopilot.isOn()) return "Kit Autopilot is off on this server";
		if (makesKits && !Autopilot.isOn(Part.BUYER)) return "switch on Kit Buyer in the Autopilot tab first";
		long free = Minecraft.getInstance().player.getInventory().getNonEquipmentItems().stream().filter(ItemStack::isEmpty).count();
		if (free < FEWEST_FREE && !places.containsKey(Spot.STASH) && !places.containsKey(Spot.WOOD)) return "empty your bag first, " + FEWEST_FREE + " slots have to be free";
		return null;
	}

	@Override
	protected String begin() {
		if (tracker.storage() == null) return "join a world first";
		String why = whyNot();
		if (why != null) return why;
		if (!tracker.settings().countInventory) {
			tracker.settings().countInventory = true;
			tracker.changed();
			tell("What you carry counts for the plan from now on");
		}
		if (settings.log) {
			journal = new Journal(pos(Spot.VILLAGERS));
			journal.begin(settings, places);
			journal.state("");
		}
		sellers = new Sellers(tracker, pos(Spot.VILLAGERS), settings.hallRange, macro != Config.Macro.EMERALDS ? any -> true : Sellers::isForPanes, id -> isBlocked("visit " + id));
		sellers.look(false);
		sellers.tellPlan();
		pace = new Pace(tracker);
		tracker.alsoNeed(Map.of());
		tracker.expectEmeralds(usesPanes ? Pace.EMERALD : 0);
		tracker.reach(goods::reaches);
		own = new Own(settings.kitGear.getOrDefault(GsetRunner.world(), List.of()), places.containsKey(Spot.TREES));
		tracker.keep(own::has);
		Hands.spare(stack -> Own.isGear(stack) && !own.has(stack));
		Autopilot.onlyTrade(offer -> false);
		Autopilot.holdSticks(true);
		return null;
	}

	/** A silverfish may still follow from the farm. */
	@Override
	protected boolean expectsDamage() {
		return super.expectsDamage() || calmAt > ticks;
	}

	@Override
	protected void end() {
		// What it opened is in the way now, and may have things of the player in its slots.
		if (current != null && player() != null && (current instanceof Unpack || player().containerMenu != player().inventoryMenu)) player().closeContainer();
		noteGear();
		tracker.expectEmeralds(0);
		Autopilot.pause(false);
		tracker.reach(null);
		tracker.keep(null);
		Hands.spare(null);
		tracker.tradeOnlyWith(null);
		tracker.alsoNeed(Map.of());
		Autopilot.onlyTrade(null);
		Autopilot.holdSticks(false);
		StickTraderLink.release();
		if (!isOver && panes.made() > 0) tell("+" + panes.made() + " emeralds from glass panes");
		if (journal == null) return;
		journal.state("At the end");
		needsYou.forEach(line -> journal.note("Needs you: " + line));
		journal.close(isOver ? doing : "stopped while it " + progress());
	}

	/** Remembers which gear in the bag is for the kit, in case somebody stops it here. */
	private void noteGear() {
		if (own == null || client.player == null || client.level == null) return;
		List<String> gear = own.kitGear();
		List<String> old = gear.isEmpty() ? settings.kitGear.remove(GsetRunner.world()) : settings.kitGear.put(GsetRunner.world(), gear);
		if (!gear.equals(old == null ? List.of() : old)) settings.save();
	}

	@Override
	protected void tick() {
		try {
			step();
		} catch (RuntimeException e) {
			GsetRunner.LOGGER.error("Something is wrong inside the macro", e);
			over(false, "something went wrong inside the macro (" + e.getClass().getSimpleName() + "). The log says more, see Log in the menu");
		}
	}

	/** Ends all of it. */
	private void over(boolean good, String result) {
		isOver = true;
		doing = result;
		if (good) done(result);
		else fail(result);
	}

	private void step() {
		ticks++;
		own.update();
		if (current != null && ticks % LOOK_TICKS == 0) lookAtPlan();
		if (journal != null && ticks % STATE_TICKS == 0) journal.state(progress());
		String off = usesPanes ? null : StickTraderLink.whyOff();
		if (off != null) {
			over(false, off);
			return;
		}
		if (current != null) {
			Outcome outcome = work(current);
			if (outcome == null) {
				if (!takesTooLong()) return;
				drop();
				outcome = new Outcome(false, "gave up after a while: " + current.progress());
			}
			unsure |= !(current instanceof Go || current instanceof Rest);
			doing = current.progress();
			current = null;
			stepTicks = 0;
			settle = SETTLE_TICKS;
			Autopilot.holdSticks(true);
			Autopilot.pause(false);
			if (journal != null) journal.stepDone(outcome.good(), outcome.result());
			this.outcome = outcome;
			return;
		}
		if (settle-- > 0 || unsure && !isBagCertain()) return;
		if (outcome != null) {
			Outcome last = outcome;
			outcome = null;
			after.accept(last);
			if (journal != null) journal.state("Now");
		}
		sellers.look(beenThere);
		lookAtPlan();
		noteChanges();
		decide();
	}

	/**
	 * Asks the server what is really in the bag. Clicks show their result at once, also a trade that the server then
	 * does not do, and nothing corrects that after the trades have closed.
	 */
	private boolean isBagCertain() {
		if (!asked) {
			if (player().containerMenu != player().inventoryMenu || !player().inventoryMenu.getCarried().isEmpty()) return ++asking > MOST_ASKING;
			if (!clicks.ready()) return false;
			asked = true;
			asking = 0;
			emeraldsShown = emeraldsCarried();
			clicks.sync();
			return false;
		}
		if (!clicks.ready()) return false;
		asked = unsure = false;
		int real = emeraldsCarried();
		if (real != emeraldsShown) {
			GsetRunner.LOGGER.info("The bag showed {} emeralds, but the server says {}", emeraldsShown, real);
			if (!toldDifference) tell("Your bag showed " + emeraldsShown + " emeralds, but the server says " + real + ". Some trades did not go through, so I count " + real);
			toldDifference = true;
		}
		return true;
	}

	/** How many are in the bag right now. */
	int emeraldsCarried() {
		return goods.carried(stack -> stack.is(Items.EMERALD));
	}

	/** Also in the middle of something, so that the panel is right. */
	private void lookAtPlan() {
		if (macro == Config.Macro.EMERALDS) {
			tracker.refresh();
			return;
		}
		expectPrices();
		sums = Sums.of(tracker.plan(), tracker, logsMissing(tracker.plan()), usesPanes ? panes.packed() : 0);
		// How often the villagers restock is part of the estimate. How fast the trees grow only shows here.
		pace.rest(current instanceof Rest rest && !rest.reason().equals(TREES_BACK));
		pace.update(tracker.plan(), config.treePlugin, sellers);
	}

	/** The plan takes the best price for everything. This tells it what the villagers will ask for all of it, because it goes up whenever they sold out. */
	private void expectPrices() {
		for (int i = 0; i < PRICE_ROUNDS; i++) {
			tracker.refresh();
			double more = 0;
			int sticks = 0;
			for (Step step : tracker.plan().steps()) {
				if (step.times() < 1e-6) continue;
				if (step.method().kind() == Kind.BUY) more += Math.max(0, sellers.total(step) - step.times() * step.method().inputs().getOrDefault(Keys.EMERALD, 0.0));
				else if (step.method().kind() == Kind.SELL && isSticks(step)) sticks = (int) Math.ceil(sellers.total(step) / Math.ceil(step.times()) - 1e-6);
			}
			if (sticks > 0) tracker.expectStickPrice(sticks);
			dearer = Math.ceil(more - 1e-6);
			alsoNeed();
		}
		tracker.refresh();
	}

	private boolean takesTooLong() {
		// These wait for something, and look after themselves.
		if (current instanceof Lumberjack || current instanceof XpFarm || current instanceof UseStation || current instanceof Rest) return false;
		String progress = current.progress();
		if (!progress.equals(lastProgress)) stepTicks = 0;
		lastProgress = progress;
		return ++stepTicks > LONGEST_STEP;
	}

	// Trying things

	private void noteChanges() {
		if (tracker.stock().equals(before)) return;
		before = tracker.stock();
		changedAt = ticks;
		secondChances = 0;
		tries.clear();
		noteGear();
	}

	/** Does this next. What fails, or changes nothing a few times, is left alone for a while. */
	void start(String stage, String key, Job job, Consumer<Outcome> then) {
		if (!stage.equals(this.stage)) {
			this.stage = stage;
			GsetRunner.LOGGER.info("Stage: {}", stage);
		}
		if (journal != null) journal.step(stage + ", " + job.name(), job.progress() + " [" + key + "]");
		current = job;
		// They would click in the same screens.
		Autopilot.pause(job instanceof Barter || job instanceof Crafting || job instanceof Unpack);
		after = outcome -> {
			if (!outcome.good()) block(key, outcome.result());
			else if (tries.merge(key, 1, Integer::sum) >= TRIES) block(key, outcome.result() + " " + TRIES + " times, but nothing changed");
			then.accept(outcome);
		};
	}

	void start(String stage, String key, Job job) {
		start(stage, key, job, outcome -> {});
	}

	private void block(String key, String reason) {
		log("Leaves \"" + key + "\" alone for a while: " + reason);
		blocked.put(key, new Blocked(ticks + (reason.endsWith(Visit.SLEEPS) ? SLEEP_TICKS : BLOCKED_TICKS), reason));
	}

	private boolean isBlockedNow(Blocked there) {
		return there.until() > ticks;
	}

	boolean isBlocked(String key) {
		Blocked there = blocked.get(key);
		if (there == null) return false;
		if (isBlockedNow(there)) return true;
		blocked.remove(key);
		tries.remove(key);
		return false;
	}

	/** Remembers something that comes back by itself. */
	void waitFor(int in, String reason) {
		if (in <= 0 || waitReason != null && waitTicks <= in) return;
		waitTicks = in;
		waitReason = reason;
	}

	private void decide() {
		needsYou.clear();
		waitReason = null;
		if (macro == Config.Macro.EMERALDS) {
			makeEmeralds();
			return;
		}
		KitPlan plan = tracker.plan();
		if (plan.complete() >= tracker.kit().wanted) {
			finish();
			return;
		}
		// Panes on the ground are gone after a few minutes.
		if (usesPanes && panes.isUnfinished() && panes.next(paneXp)) return;
		paneXp = false;
		if (isWoodNearer() ? lookIntoChests() || index() : index() || lookIntoChests()) return;
		if (!toldSums) {
			toldSums = true;
			pace.begin();
			tell(sums.describe(macro == Config.Macro.BOTH && usesPanes));
			logPlan(plan);
			Step sale = stickSale(plan);
			int best = sale == null ? 0 : (int) sellers.forStep(sale).stream().mapToDouble(Seller::price).min().orElse(0);
			if (best > 0 && sums.price() > best + 0.5) tell("The cheapest fletcher takes " + best + " sticks for an emerald. Others ask for more, and so do all of them after they sold out, so I count " + Math.round(sums.price()));
			warnOfAnvil(plan);
			tellWhatIsKept(plan);
			tellOutOfReach();
		}
		if (earn(plan) || wood(plan) || sell(plan, false) || buy(plan) || shelves(plan) || make(plan) || goToVillagers()) return;
		if (hands.freeSlots() <= 1) needsYou.add("Your bag is full. Empty it a little, or show me a stash chest");
		if (sellers.sleeping() > 0) waitFor(SLEEP_TICKS, "the villagers are awake");
		blocked.values().stream().filter(there -> isBlockedNow(there) && there.reason().endsWith(Visit.SLEEPS)).forEach(there -> waitFor((int) (there.until() - ticks), "the villagers are awake"));
		if (sell(plan, true)) return;
		if ((!isWaiting() || settings.xpBeforeWaiting || usesPanes) && combine(plan)) return;
		if (goBackToVillagers() || rest()) return;
		finish();
	}

	/** Whether something comes back by itself that is worth waiting for. */
	private boolean isWaiting() {
		return settings.waits && waitReason != null && ticks - changedAt < LONGEST_WAIT;
	}

	/** Stands still until something comes back. @return false if nothing does */
	private boolean rest() {
		if (!isWaiting()) return false;
		// Nobody loses anything that lies in a chest.
		if (usesPanes && panes.bank(0)) return true;
		// They only restock while somebody is around.
		if (!pos(Spot.VILLAGERS).closerToCenterThan(player().position(), IN_SIGHT) && !isBlocked("go to villagers")) {
			start("Villagers", "go to villagers", new Go(pos(Spot.VILLAGERS), 3, "your villagers"));
			return true;
		}
		stage = "";
		current = new Rest(Math.clamp(waitTicks, 20, LONGEST_REST), waitTicks, waitReason);
		if (journal != null) journal.step("Waiting", current.progress());
		after = outcome -> {};
		return true;
	}

	/** Trades glass panes for as long as the player lets it. */
	private void makeEmeralds() {
		if (panes.isUnfinished() && panes.next(false)) return;
		if (index() || lookInto(pos(Spot.EMERALDS), Spot.EMERALDS.name, true)) return;
		if (!toldSums) {
			toldSums = true;
			pace.begin();
			double factor = Panes.factor(sellers);
			if (factor > 0) tell(String.format(java.util.Locale.ROOT, "An emerald becomes about %.1f here. You have %,d", factor, panes.stored() + emeraldsCarried()));
			logVillagers();
		}
		if (!panes.isStashFull() && panes.next(false) || goToVillagers()) return;
		if (sellers.sleeping() > 0) waitFor(SLEEP_TICKS, "the villagers are awake");
		if (goBackToVillagers() || !panes.isStashFull() && rest() || panes.bank(0)) return;
		blocked.values().stream().filter(this::isBlockedNow).forEach(why -> needsYou.add(why.reason()));
		sellers.leftOut().values().forEach(needsYou::add);
		if (panes.isStashFull()) needsYou.add("Your emerald stash is full. Place another chest next to it");
		needsYou.forEach(line -> tell("Needs you: " + line));
		over(true, (panes.made() > 0 ? "+" + panes.made() + " emeralds in " + count(panes.rounds(), "round", "rounds") : "no emeralds made") + (needsYou.isEmpty() ? "" : ". The rest needs you, see the menu"));
	}

	/** Gets the emeralds for the kits together before anything is bought, and a few more to begin with when XP is missing. */
	private boolean earn(KitPlan plan) {
		if (!usesPanes) return false;
		if (panes.unpack(sums.needed() - sums.have() + sums.packed())) return true;
		int missing = sums.needed() + (xpMissing(plan) > 0 ? SEED : 0) - sums.have();
		if (missing <= 0) return false;
		if (macro == Config.Macro.BOTH) return panes.next(false);
		missing = sums.needed() - sums.have();
		if (missing > 0) needsYou.add("Your emerald stash is " + count(missing, "emerald", "emeralds") + " short for the kits. Run Emeralds first, or pick Both");
		return false;
	}

	private void logPlan(KitPlan plan) {
		if (journal == null) return;
		plan.lines().forEach((want, line) -> journal.note("Kit: " + line.have() + " of " + line.need() + " " + want));
		for (Step step : plan.steps()) journal.note(String.format(java.util.Locale.ROOT, "Plan: %s, %.1f missing of %.1f, %s", step.output(), step.missing(), step.need(), step.method().how()));
		logVillagers();
	}

	private void logVillagers() {
		if (journal == null) return;
		sellers.all().forEach(trader -> journal.note("Villager: " + trader.displayName() + " at " + trader.pos.toShortString() + ", restocks in " + trader.restocksIn() / 20 + " s: " + trader.offers.stream()
				.map(offer -> offer.cost().getCount() + " " + kittracker.Offer.key(offer.cost()) + (offer.extra().isEmpty() ? "" : " + " + offer.extra().getCount() + " " + kittracker.Offer.key(offer.extra())) + " > " + offer.gives().getCount() + " " + kittracker.Offer.key(offer.gives()) + " (" + offer.uses() + "/" + offer.maxUses() + ")").collect(Collectors.joining(", "))));
	}

	/** Emeralds that the player may have thought of, but that no villager gets to see. */
	private void tellOutOfReach() {
		int emeralds = tracker.outOfReach(Keys.EMERALD);
		if (emeralds <= 0 || toldOutOfReach || sums.needed() <= sums.have()) return;
		toldOutOfReach = true;
		tell(count(emeralds, "more emerald is", "more emeralds are") + " in an ender chest, a shulker box or far away. I can't get to those, so they don't count. Put them in a chest here to use them");
	}

	// Chests

	boolean fetch(String stage, List<Want> wants, int spare) {
		List<Want> missing = wants.stream().filter(want -> goods.carried(want.item()) < want.count()).toList();
		if (missing.isEmpty()) return false;
		String key = "fetch " + missing.stream().map(Want::name).collect(Collectors.joining(", "));
		if (isBlocked(key)) return false;
		start(stage, key, new Fetch(goods, wants, spare));
		return true;
	}

	/** Whether this is carried or lies in a chest that the player opened. */
	private boolean isThere(Want want) {
		return goods.carried(want.item()) + goods.stored(want.item()) >= want.count();
	}

	/** Whether everything for this can be brought together. Says what is in the way if not. */
	private boolean canFetch(List<Want> wants) {
		for (Want want : wants) {
			if (goods.carried(want.item()) >= want.count()) continue;
			if (!isThere(want)) {
				needsYou.add(want.name() + " for the plan is in a shulker box, an ender chest or far away. Put it in a chest here and open that once");
				return false;
			}
		}
		return true;
	}

	/** Whether the next step can do without it. A few emeralds are always good to have. */
	private boolean isIdle(ItemStack stack) {
		return isForPlan(stack) && !Goods.isStick(stack) && (!stack.is(Items.EMERALD) || goods.slots(any -> any.is(Items.EMERALD)) > EMERALD_SLOTS);
	}

	/** How often it has to walk for this many slots of something, with so many free ones. */
	private static int trips(int slots, int free) {
		return Math.ceilDiv(slots, Math.max(1, free));
	}

	/** Brings books, gear and the like to the barrels, so that the whole bag is there for something else. Only worth it when the bag is too small for that. */
	boolean stow() {
		return goods.carried(this::isIdle) > 0 && storeGoods("what is not needed yet", this::isIdle);
	}

	/** To the barrels in the workshop, or else where there is room. */
	private boolean storeGoods(String what, Predicate<ItemStack> item) {
		if (depot.middle() != null && !depot.isSeen() && depot.chests().isEmpty() && !isBlocked("go to workshop")) {
			start("Storage", "go to workshop", new Go(depot.middle(), 3, "your workshop"));
			return true;
		}
		List<BlockPos> open = depot.chests().stream().filter(chest -> !goods.isFull(chest)).toList();
		String key = "store " + what;
		if (!open.isEmpty() && !isBlocked(key + " in barrels")) {
			start("Storage", key + " in barrels", new Store(open, "the barrels in your workshop", item), outcome -> broughtGear = false);
			return true;
		}
		if (depot.middle() != null && open.isEmpty()) needsYou.add(depot.chests().isEmpty() ? "Place a few barrels next to your workstations. Books and gear wait there while I chop" : "The barrels in your workshop are full. Place another one");
		for (Spot spot : List.of(Spot.STASH, Spot.WOOD)) if (places.containsKey(spot) && store(spot, what + " in " + spot.name, item)) return true;
		return false;
	}

	/** Makes room. Every step looks first whether it needs that. */
	boolean putAway() {
		if (goods.carried(Take::isEmerald) > 0 && places.containsKey(Spot.EMERALDS) && panes.bank(0)) return true;
		Spot woodChest = places.containsKey(Spot.WOOD) ? Spot.WOOD : Spot.STASH;
		Predicate<ItemStack> wood = stack -> Goods.isWood(stack) || Goods.isStick(stack) || Goods.isSapling(stack);
		if (goods.carried(wood) > 0 && places.containsKey(woodChest) && store(woodChest, "wood", wood)) return true;
		if (goods.carried(this::isFinished) > 0 && places.containsKey(Spot.STASH) && store(Spot.STASH, "finished gear", this::isFinished)) return true;
		return goods.carried(this::isForPlan) > 0 && storeGoods("goods", this::isForPlan);
	}

	private boolean store(Spot spot, String what, Predicate<ItemStack> item) {
		String key = "store " + what;
		if (isBlocked(key)) return false;
		// Gear for the anvil may go with it.
		start("Storage", key, new Store(pos(spot), spot.name, item), outcome -> broughtGear = false);
		return true;
	}

	/** Things the plan uses or makes. What the player keeps and the last meal stay in the bag. */
	private boolean isForPlan(ItemStack stack) {
		if (stack.isDamaged() || tracker.isKept(stack) || Hands.isMeal(stack) && goods.slots(Hands::isMeal) <= 1) return false;
		if (isFinished(stack) || isBegun(stack)) return true;
		String key = Goods.key(stack);
		if (key.isEmpty() || Goods.isWood(stack)) return false;
		KitPlan plan = tracker.plan();
		if (stack.is(Items.EMERALD) || stack.is(Items.BOOK) || stack.is(Items.STICK) || stack.is(Items.BOOKSHELF) || stack.is(Items.ENCHANTED_BOOK)) return true;
		return plan.used(tracker.methods()).keySet().stream().anyMatch(used -> used.equals(key) || Keys.isChoice(used) && tracker.methods().members(used).contains(key));
	}

	/** Gear that already has some of its enchantments. */
	private boolean isBegun(ItemStack stack) {
		return Things.of(stack) instanceof Gear gear && !gear.isBook() && tracker.plan().jobs().stream().anyMatch(job -> job.owned() && job.start().equals(gear));
	}

	/** Gear that is as the kit wants it. */
	private boolean isFinished(ItemStack stack) {
		return !tracker.isKept(stack) && Things.of(stack) instanceof Gear gear && !gear.enchants().isEmpty() && tracker.plan().lines().keySet().stream().anyMatch(want -> want instanceof Gear wanted && !wanted.enchants().isEmpty() && gear.covers(wanted));
	}

	// Looking around

	private boolean lookIntoChests() {
		for (Spot spot : List.of(Spot.WOOD, Spot.EMERALDS, Spot.STASH)) {
			if (!places.containsKey(spot)) continue;
			BlockPos main = pos(spot);
			// Others may have been at it since it was last open.
			if (lookInto(main, spot.name, true)) return true;
			// What stands around it is only known up close.
			if (!main.closerToCenterThan(player().position(), IN_SIGHT) || looked.size() >= MOST_CHESTS) continue;
			for (BlockPos pos : BlockPos.betweenClosed(main.offset(-CHEST_RANGE, -2, -CHEST_RANGE), main.offset(CHEST_RANGE, 2, CHEST_RANGE))) {
				if (!grindworker.Chests.isChest(state(pos))) continue;
				BlockPos chest = grindworker.Chests.main(client.level, pos.immutable());
				if (lookInto(chest, "the chest at " + pos.toShortString(), spot == Spot.WOOD && goods.isIn(chest, stack -> Goods.isWood(stack) || Goods.isStick(stack)))) return true;
			}
		}
		// What the plan counts on has to be there. Others may have been at it, or it was moved with another client.
		if (sums.needed() > emeraldsCarried()) for (BlockPos chest : goods.notSeenSince(begun, stack -> stack.is(Items.EMERALD))) if (looked.size() < MOST_CHESTS && lookInto(chest, "the chest at " + chest.toShortString(), true)) return true;
		if (depot.isSeen()) for (BlockPos barrel : depot.chests()) if (lookInto(barrel, "the barrel at " + barrel.toShortString(), false)) return true;
		return false;
	}

	/** Whether the wood chest is on the way to the villagers. */
	private boolean isWoodNearer() {
		return places.containsKey(Spot.WOOD) && pos(Spot.WOOD).distToCenterSqr(player().position()) < pos(Spot.VILLAGERS).distToCenterSqr(player().position());
	}

	/** Opens every villager once, because only then the prices are known. */
	private boolean index() {
		return !knowsVillagers() && goToVillagers() || meetVillagers();
	}

	private boolean knowsVillagers() {
		return beenThere || sellers.knowsAnyone();
	}

	/** Once in every run, to see who is there. */
	private boolean goToVillagers() {
		if (beenThere) return false;
		beenThere = true;
		if (pos(Spot.VILLAGERS).closerToCenterThan(player().position(), IN_SIGHT / 2)) settle = 1;
		else start("Villagers", "go to villagers", new Go(pos(Spot.VILLAGERS), 3, "your villagers"));
		return true;
	}

	/** Looks at the trades of everyone who may sell something and was not opened yet. */
	private boolean meetVillagers() {
		Autopilot.onlyTrade(offer -> false);
		Villager next = sellers.unknown(id -> isBlocked("look " + id));
		if (next == null) {
			Autopilot.onlyTrade(sellers::isBest);
			return false;
		}
		String who = "the " + next.getVillagerData().profession().value().name().getString().toLowerCase(java.util.Locale.ROOT) + " at " + next.blockPosition().toShortString();
		UUID id = next.getUUID();
		Sellers.Count count = sellers.count();
		start("Index", "look " + id, new Visit(id, next.blockPosition(), who, "opens villager " + (count.known() + 1) + " of " + count.all() + ", " + who, 0), outcome -> {
			if (!outcome.good()) leaveOut(id, outcome.result());
		});
		return true;
	}

	/** @param again also when it was opened before */
	private boolean lookInto(BlockPos chest, String name, boolean again) {
		String empty = GsetRunner.world() + chest;
		if (looked.contains(chest) || !again && (goods.isKnown(chest) || EMPTY.contains(empty)) || isBlocked("look " + chest)) return false;
		looked.add(chest);
		start("Storage", "look " + chest, new Look(chest, name), outcome -> {
			if (outcome.good() && !goods.isKnown(chest)) EMPTY.add(empty);
			else EMPTY.remove(empty);
		});
		return true;
	}

	/** Villagers move around, so the ones it did not get to get another chance once everything else is done. */
	private boolean goBackToVillagers() {
		if (sellers.leftOut().isEmpty() || secondChances >= SECOND_CHANCES) return false;
		secondChances++;
		GsetRunner.LOGGER.info("Another try with {} of the villagers", sellers.leftOut().size());
		for (UUID id : sellers.leftOut().keySet()) {
			for (String key : List.of("look " + id, "visit " + id)) {
				blocked.remove(key);
				tries.remove(key);
			}
		}
		sellers.letBackIn();
		settle = SETTLE_TICKS;
		return true;
	}

	/** Without this villager the plan may look different. A sleeping one is back in the morning. */
	void leaveOut(UUID id, String reason) {
		if (!reason.endsWith(Visit.SLEEPS)) sellers.leaveOut(id, reason);
	}

	private void visit(String stage, Seller seller, String doing) {
		start(stage, "visit " + seller.trader().id, new Visit(seller.trader().id, seller.pos(), seller.who(), doing, 0), outcome -> {
			if (!outcome.good()) leaveOut(seller.trader().id, outcome.result());
		});
	}

	// Wood and emeralds

	private int logsMissing(KitPlan plan) {
		return Sums.logsMissing(plan, tracker);
	}


	/** The step that sells sticks, or null. */
	private Step stickSale(KitPlan plan) {
		return plan.steps().stream().filter(step -> step.method().kind() == Kind.SELL && isSticks(step)).findFirst().orElse(null);
	}

	private boolean isLog(String key) {
		return tracker.methods().members("#minecraft:logs").contains(key);
	}

	/** Whether this step sells sticks. */
	private boolean isSticks(Step step) {
		return step.method().inputs().containsKey(STICK);
	}

	/** Whether enough of the trees are back for what is missing. */
	private boolean areTreesBack(int logs) {
		if (field == null || !client.level.isLoaded(field.corner())) return false;
		double grown = field.grown(client.level);
		return grown >= MOST_GROWN || grown * field.size() / 4 * LOGS_PER_TREE >= logs;
	}

	private boolean wood(KitPlan plan) {
		int logs = logsMissing(plan);
		if (logs <= 0) return false;
		if (!places.containsKey(Spot.TREES)) {
			needsYou.add(logs + " logs are missing. Show me your trees, or bring wood");
			return false;
		}
		if (tooHigh) needsYou.add("Logs hang too high at your trees, and nothing grows below them. Put a stack of dirt in your bag for me to climb on");
		if (treesBackAt > ticks && !areTreesBack(logs)) {
			waitFor((int) (treesBackAt - ticks), TREES_BACK);
			return false;
		}
		if (isBlocked("chop") || isBlocked("go to trees")) return false;
		// Without a chest a bag full of wood has to be sold first.
		boolean oneLoad = !places.containsKey(Spot.WOOD) && !places.containsKey(Spot.STASH);
		if (oneLoad && isLoaded(roomForSticks())) return false;
		int need = woodSlots(logs);
		// The bag has no room for that, and not for a whole tree either.
		int least = Math.min(need + LITTER, SPARE + 1);
		if (hands.freeSlots() < least && putAway()) return true;
		int room = hands.freeSlots() - LITTER;
		if (trips(need, room) > trips(need, room + goods.slots(this::isIdle)) && stow()) return true;
		if (saplings(least - 1)) return true;
		if (!pos(Spot.TREES).closerToCenterThan(player().position(), 6)) {
			start("Wood", "go to trees", new Go(pos(Spot.TREES), 2, "your trees"));
			return true;
		}
		int had = goods.carried(Goods::isWood);
		start("Wood", "chop", new Lumberjack(Lumberjack.ALL, () -> {
			tracker.refresh();
			return logsMissing(tracker.plan()) <= 0 || oneLoad && isLoaded(roomForSticks());
		}), outcome -> {
			tracker.refresh();
			boolean full = hands.freeSlots() <= 1 || oneLoad && isLoaded(roomForSticks());
			tooHigh = outcome.result().contains("too high");
			if (outcome.result().contains("no axe is left")) {
				block("chop", "your axe is about to break. Bring a new one");
				return;
			}
			// No tree is left, so there is no point in standing here.
			if (!full && logsMissing(tracker.plan()) > 0) {
				treesBackAt = ticks + TREE_TICKS;
				blocked.remove("chop");
			}
			GsetRunner.LOGGER.info("{} logs", goods.carried(Goods::isWood) - had);
		});
		return true;
	}

	/** Slots for all the logs that come down there. */
	private int woodSlots(int logs) {
		if (!config.treePlugin || field == null) return Math.ceilDiv(logs, STACK);
		double grown = client.level.isLoaded(field.corner()) ? field.grown(client.level) : 1;
		return Math.ceilDiv(Math.max(logs, (int) (grown * field.size() / 4 * MOST_PER_TREE)), STACK);
	}

	/** Takes along as many saplings as the whole rectangle takes. @param spare slots to leave empty */
	private boolean saplings(int spare) {
		if (field == null && client.level.isLoaded(pos(Spot.TREES))) field = Field.near(client.level, pos(Spot.TREES), config.treeRange);
		if (field == null) return false;
		int there = goods.carried(this::isSpruceSapling) + goods.stored(this::isSpruceSapling);
		if (there < field.size()) needsYou.add("Your trees stand on " + field.describe() + " podzol, which takes " + field.size() + " spruce saplings. You have " + there);
		return there > 0 && fetch("Wood", List.of(new Want("spruce saplings", this::isSpruceSapling, Math.min(there, field.size()))), spare);
	}

	private boolean isSpruceSapling(ItemStack stack) {
		return stack.is(Items.SPRUCE_SAPLING) && Goods.isSapling(stack);
	}

	/** Slots that are free again as soon as a fletcher has the sticks. */
	private int stickSlots() {
		return goods.slots(Goods::isStick);
	}

	/** What the sticks, planks and logs in the bag make together. */
	private int sticksCarried() {
		return Goods.carriedSticks() + STICKS_PER_PLANK * goods.carried(Goods::isPlank) + STICKS_PER_LOG * goods.carried(Goods::isLog);
	}

	/** The same for what lies in the chests. */
	private int sticksStored() {
		return goods.stored(Goods::isStick) + STICKS_PER_PLANK * goods.stored(Goods::isPlank) + STICKS_PER_LOG * goods.stored(Goods::isLog);
	}

	/** Slots for wood and sticks together. */
	private int slotsForSticks() {
		return hands.freeSlots() + stickSlots() + goods.slots(Goods::isWood);
	}

	/** Slots to leave empty when wood is brought, as it takes eight times the room as sticks. Stick Trader makes them bit by bit. */
	private int spareForSticks() {
		return Math.clamp(slotsForSticks() * 2 / 3, CROWDED + 1, SPARE_FOR_STICKS);
	}

	/** The same, when the sticks in the bag already take some of it. */
	private int spareNow() {
		return Math.max(CROWDED, spareForSticks() - stickSlots());
	}

	/** How many sticks' worth of logs fit in the bag. */
	private int roomForSticks() {
		return Math.max(0, slotsForSticks() - spareForSticks()) * STACK * STICKS_PER_LOG;
	}

	/** Whether the wood takes fewer walks once everything else is out of the bag. */
	private boolean isInTheWay(int sticks) {
		int idle = goods.slots(this::isIdle) * STACK * STICKS_PER_LOG;
		return trips(sticks, roomForSticks()) > trips(sticks, roomForSticks() + idle);
	}

	/** Whether the bag has about this many sticks' worth of wood, or has no room for more. */
	private boolean isLoaded(int sticks) {
		int carried = sticksCarried();
		int room = roomForSticks();
		return carried >= (sticks < room ? sticks : room * LOADED) || carried >= Sellers.USUAL_STICKS && hands.freeSlots() <= spareNow();
	}

	/** Brings what is in the chests for this many sticks. @return whether it is on the way */
	private boolean load(int sticks) {
		if (isLoaded(sticks)) return false;
		int most = Math.min(sticks, roomForSticks());
		return bring("sticks", Goods::isStick, 1, most) || bring("logs", Goods::isLog, STICKS_PER_LOG, most) || bring("planks", Goods::isPlank, STICKS_PER_PLANK, most);
	}

	/** @param worth how many sticks one of them makes */
	private boolean bring(String name, Predicate<ItemStack> item, int worth, int sticks) {
		int stored = goods.stored(item);
		int missing = sticks - sticksCarried();
		if (stored <= 0 || missing <= 0) return false;
		if (hands.freeSlots() <= spareNow() && putAway()) return true;
		return fetch("Emeralds", List.of(new Want(name, item, goods.carried(item) + Math.min(stored, Math.ceilDiv(missing, worth)))), spareNow());
	}

	/** Whether the trees give more later, and the plan needs it. */
	private boolean isWoodComing(KitPlan plan) {
		return treesBackAt > ticks && logsMissing(plan) > 0;
	}

	/** @param sticks how many the plan still sells */
	private void sellSticks(Seller seller, int sticks) {
		int had = sticksCarried();
		boolean likely = sellers.isLikely(seller.trader());
		int price = seller.offer().cost().getCount();
		// Somebody who asks for more than usual has to wait until the cheaper ones are sold out.
		StickTraderLink.limit(likely ? price : 0);
		StickTraderLink.enough(Math.max(sticks, price));
		String key = "visit " + seller.trader().id;
		start("Emeralds", key, new Visit(seller.trader().id, seller.pos(), seller.who(), "sells sticks to " + seller.who(), price), outcome -> {
			StickTraderLink.release();
			String problem = StickTraderLink.problem();
			if (outcome.result().equals(Visit.NO_STICKS)) block("sell sticks", outcome.result());
			else if (!outcome.good()) leaveOut(seller.trader().id, outcome.result());
			else if (sticksCarried() >= had && !problem.isEmpty()) block("sell sticks", "Stick Trader sold nothing: " + problem);
			else if (sticksCarried() >= had && !likely) block(key, seller.who() + " took no sticks");
		});
		Autopilot.holdSticks(false);
	}

	/** @param rest whether to sell a small load too, because there is nothing else to do */
	private boolean sell(KitPlan plan, boolean rest) {
		for (Step step : plan.steps()) {
			if (step.method().kind() != Kind.SELL) continue;
			List<Seller> all = sellers.forStep(step);
			String input = step.method().inputs().keySet().iterator().next();
			String what = goods.want(input, 1).name();
			if (all.isEmpty()) {
				needsYou.add(Math.round(step.missing()) + " emeralds are missing, and no villager here buys " + what);
				continue;
			}
			List<Seller> open = sellers.now(all, true);
			if (open.isEmpty()) {
				waitForRestock(all, "the villagers buy " + what + " again");
				continue;
			}
			Seller seller = open.stream().min(Comparator.comparingDouble(any -> any.price() * 4 + Math.sqrt(any.pos().distToCenterSqr(player().position())))).orElseThrow();
			int price = seller.offer().cost().getCount();
			if (isSticks(step)) {
				if (isBlocked("sell sticks")) continue;
				// Enough for everyone who still buys, or for what is missing.
				int uses = open.stream().mapToInt(any -> any.offer().maxUses() - (any.trader().restocksIn() > 0 ? any.offer().uses() : 0)).sum();
				int sticks = (int) Math.ceil(Math.min(Math.ceil(step.times()), uses) * price * Sums.WOOD_MARGIN);
				int there = Math.min(sticks, sticksCarried() + sticksStored());
				if (there < price) continue;
				// Without a little room no log turns into sticks. The wood stays if the other things make enough.
				boolean tight = hands.freeSlots() + stickSlots() <= CROWDED;
				if ((tight || sticksCarried() < there && isInTheWay(there)) && stow()) return true;
				if (tight && putAway()) return true;
				if (roomForSticks() == 0) needsYou.add("Your bag is too full for wood. Empty it a little");
				if (load(sticks)) return true;
				if (sticksCarried() < price) continue;
				if (!isLoaded(sticks) && isWoodComing(plan) && sticksCarried() < (rest ? LEAST_TRADES * price : LEAST_STICKS)) continue;
				sellSticks(seller, sticks);
				return true;
			}
			if (step.ready() < 1) continue;
			Want want = goods.want(input, Math.min(step.ready(), seller.offer().maxUses()) * price);
			if (!canFetch(List.of(want))) continue;
			if (goods.carried(want.item()) < price && hands.freeSlots() <= SPARE && putAway()) return true;
			if (fetch("Emeralds", List.of(want), SPARE)) return true;
			visit("Emeralds", seller, "sells " + what + " to " + seller.who());
			return true;
		}
		return false;
	}

	void waitForRestock(List<Seller> sellers, String reason) {
		sellers.stream().mapToInt(seller -> {
			Blocked blocked = this.blocked.get("visit " + seller.trader().id);
			// Somebody who had not restocked yet when they should have is worth another visit later.
			int again = blocked == null ? 0 : (int) (blocked.until() - ticks);
			return Math.max(again, seller.trader().soldOut(seller.offer()) ? seller.trader().restocksIn() : 0);
		}).filter(in -> in > 0).min().ifPresent(in -> waitFor(in + 20, reason));
	}

	// Trades

	private boolean buy(KitPlan plan) {
		for (Step step : plan.steps()) {
			if (step.method().kind() != Kind.BUY) continue;
			String what = goods.want(step.output(), 1).name();
			List<Seller> all = sellers.forStep(step);
			if (all.isEmpty()) continue;
			if (Autopilot.isTooDear(all.getFirst().price())) {
				needsYou.add(what + " costs " + all.getFirst().offer().cost().getCount() + " emeralds, over your highest price in the Autopilot tab");
				continue;
			}
			List<Seller> open = sellers.now(all, !settings.waits);
			if (open.isEmpty()) {
				waitForRestock(all, what + " is for sale again");
				continue;
			}
			Seller seller = open.getFirst();
			int times = (int) Math.ceil(step.missing() / seller.offer().gives().getCount());
			List<Want> once = payment(seller, 1);
			if (once.stream().anyMatch(want -> !isThere(want))) continue;
			// Everything it takes, as far as it is there.
			int stocked = seller.offer().maxUses() - (seller.trader().restocksIn() > 0 ? seller.offer().uses() : 0);
			int able = Math.max(1, Math.min(times, stocked));
			while (able > 1 && payment(seller, able).stream().anyMatch(want -> !isThere(want))) able--;
			// Books take a slot each, and shelves stack.
			ItemStack gives = seller.offer().gives();
			List<Want> payment = payment(seller, able);
			int room = Math.min(Math.ceilDiv(able * gives.getCount(), gives.getMaxStackSize()), CROWDED);
			int paid = payment.stream().mapToInt(want -> Math.ceilDiv(Math.max(0, want.count() - goods.carried(want.item())), STACK)).sum();
			if (hands.freeSlots() < Math.min(room + paid, CROWDED + 2) && putAway()) return true;
			if (fetch("Trades", payment, room)) return true;
			if (once.stream().anyMatch(want -> goods.carried(want.item()) < want.count())) {
				canFetch(once);
				continue;
			}
			visit("Trades", seller, "buys " + what + " from " + seller.who());
			return true;
		}
		return false;
	}

	private List<Want> payment(Seller seller, int times) {
		List<Want> wants = new ArrayList<>();
		wants.add(goods.want(kittracker.Offer.key(seller.offer().cost()), (double) seller.offer().cost().getCount() * times));
		if (!seller.offer().extra().isEmpty()) wants.add(goods.want(kittracker.Offer.key(seller.offer().extra()), (double) seller.offer().extra().getCount() * times));
		return wants;
	}

	private boolean shelves(KitPlan plan) {
		for (Step step : plan.steps()) {
			if (step.method().kind() != Kind.GATHER || !step.method().inputs().containsKey(BOOKSHELF) || step.ready() < 1) continue;
			Want shelves = goods.want(BOOKSHELF, step.ready());
			if (!canFetch(List.of(goods.want(BOOKSHELF, 1)))) continue;
			// One slot for the shelves and one for the books.
			if (hands.freeSlots() < (goods.carried(shelves.item()) > 0 ? 1 : 2) && putAway()) return true;
			if (fetch("Books", List.of(shelves), 1)) return true;
			if (isBlocked("shelves")) continue;
			if (workbench.center() != null && !workbench.center().closerToCenterThan(player().position(), 5) && !isBlocked("go to workshop")) {
				start("Books", "go to workshop", new Go(workbench.center(), 2, "your workshop"));
				return true;
			}
			start("Books", "shelves", new Shelves(Math.min(goods.carried(shelves.item()), (int) step.ready())));
			return true;
		}
		return false;
	}

	// Workstations

	private boolean make(KitPlan plan) {
		Map<String, Double> used = plan.used(tracker.methods());
		for (Step step : plan.steps()) {
			Station station = switch (step.method().kind()) {
				case CRAFT -> Station.CRAFTING_TABLE;
				case SMELT -> Station.FURNACE;
				case BREW -> Station.BREWING_STAND;
				default -> null;
			};
			if (station == null || step.ready() < 1) continue;
			// Planks and sticks for the fletchers are made on the way there.
			if (step.method().kind() == Kind.CRAFT && used.getOrDefault(step.output(), 0.0) - step.have() < 1e-6) continue;
			Part part = switch (station) {
				case CRAFTING_TABLE -> Part.CRAFTER;
				case FURNACE -> Part.SMELTER;
				default -> Part.BREWER;
			};
			if (!Autopilot.isOn(part)) {
				needsYou.add("Switch on everything in the Autopilot tab to make " + goods.want(step.output(), 1).name());
				continue;
			}
			if (hands.freeSlots() <= CROWDED + 1 && putAway()) return true;
			double times = step.ready();
			if (step.method().kind() == Kind.CRAFT) times = Math.min(times, Math.ceil((used.getOrDefault(step.output(), 0.0) - step.have()) / step.method().count() - 1e-6));
			List<Want> inputs = inputs(step.method(), times);
			if (!canFetch(inputs(step.method(), 1))) continue;
			List<Want> all = new ArrayList<>(inputs);
			if (station == Station.FURNACE) addFuel(all, "minecraft:coal|minecraft:charcoal", times / 8);
			if (station == Station.BREWING_STAND) addFuel(all, "minecraft:blaze_powder", Math.max(1, times / BOTTLES / 20));
			if (fetch("Workshop", all, CROWDED)) return true;
			if (inputs(step.method(), 1).stream().anyMatch(want -> goods.carried(want.item()) < want.count())) continue;
			if (use(station, "makes " + goods.want(step.output(), 1).name())) return true;
		}
		return false;
	}

	private List<Want> inputs(Method method, double times) {
		return method.inputs().entrySet().stream().filter(input -> !input.getKey().equals(Keys.XP)).map(input -> goods.want(input.getKey(), Math.ceil(input.getValue() * times - 1e-6))).toList();
	}

	private void addFuel(List<Want> wants, String key, double count) {
		Want fuel = goods.want(key, count);
		int there = goods.carried(fuel.item()) + goods.stored(fuel.item());
		if (there > 0) wants.add(new Want(fuel.name(), fuel.item(), Math.min(fuel.count(), there)));
	}

	/** Goes to a workstation, or gets a new one first. */
	private boolean use(Station station, String doing) {
		BlockPos unseen = workbench.unseen();
		if (workbench.find(station) == null && unseen != null && !isBlocked("go to " + unseen)) {
			start("Workshop", "go to " + unseen, new Go(unseen, 4, "your workshop"));
			return true;
		}
		BlockPos pos = workbench.find(station);
		if (pos == null) return replace(station);
		if (wanted.remove(station)) alsoNeed();
		String key = "use " + station.title;
		if (isBlocked(key)) return false;
		start("Workshop", key, new UseStation(pos, station.title, doing));
		return true;
	}

	/** Puts down a new workstation, or has the plan make one. */
	private boolean replace(Station station) {
		Want item = station == Station.ANVIL ? new Want("anvil", stack -> stack.is(ItemTags.ANVIL), 1) : goods.want(station.item, 1);
		if (!isThere(item)) {
			if (station == Station.CRAFTING_TABLE) {
				needsYou.add("Place a crafting table in your workshop");
				return false;
			}
			needsYou.add("No " + station.title + " stands in your workshop. Place one, or bring what it takes to craft one");
			if (!wanted.add(station)) return false;
			alsoNeed();
			settle = 1;
			doing = "plans a new " + station.title;
			return true;
		}
		if (goods.carried(item.item()) == 0 && hands.freeSlots() == 0 && putAway()) return true;
		if (fetch("Workshop", List.of(item), 0)) return true;
		String key = "place " + station.title;
		if (isBlocked(key)) return false;
		List<BlockPos> spots = workbench.placesFor(station);
		if (spots.isEmpty()) spots = Room.around(feet(), 4);
		start("Workshop", key, new PutBlock(spots, station.title, item.item(), station.block), outcome -> {
			// It stands there now, so the plan needs no other.
			if (outcome.good() && wanted.remove(station)) alsoNeed();
		});
		return true;
	}

	private void alsoNeed() {
		Map<String, Double> things = new HashMap<>();
		for (Station station : wanted) things.put(station.item, 1.0);
		if (wantsPotions) things.put(INFESTATION, (double) INFESTATION_POTIONS);
		if (dearer > 0) things.put(Keys.EMERALD, dearer);
		tracker.alsoNeed(things);
	}

	// XP and anvil

	private boolean combine(KitPlan plan) {
		if (!Autopilot.isOn(Part.WORKSHOP)) {
			if (!plan.jobs().isEmpty()) needsYou.add("Switch on Auto Anvil in the Autopilot tab to put the books on");
			return false;
		}
		// Making an anvil takes room, so the gear comes after that.
		if (needsAnvil(plan) && workbench.unseen() == null && workbench.find(Station.ANVIL) == null && replace(Station.ANVIL)) return true;
		if (!broughtGear && fetchForAnvil(plan)) return true;
		List<Autopilot.Work> work = Autopilot.work();
		for (Autopilot.Work next : work) {
			if (next.missing() != null || !use(Station.of(next.station()), "works on " + next.name())) continue;
			broughtGear = false;
			return true;
		}
		// The gear is still in the chest because the bag has no room for it.
		if (noRoom && work.stream().noneMatch(next -> next.missing() == null || next.onlyLevels())) {
			if (putAway()) return true;
			needsYou.add("Your bag is too full for the gear, and so are the chests. Empty them a little");
		}
		List<Integer> levels = work.stream().filter(Autopilot.Work::onlyLevels).map(Autopilot.Work::levels).sorted().toList();
		if (levels.isEmpty()) return false;
		if (usesPanes) {
			paneXp = true;
			if (panes.next(true)) return true;
			paneXp = false;
			if (!places.containsKey(Spot.XP_FARM)) {
				if (!isWaiting()) needsYou.add("Level " + levels.getFirst() + " is needed for the anvil, and the glass panes bring no XP right now");
				return false;
			}
		}
		return farm(levels);
	}

	/** Nobody may be there any more when it breaks. */
	private void warnOfAnvil(KitPlan plan) {
		double books = plan.steps().stream().filter(step -> step.method().kind() == Kind.COMBINE).mapToDouble(Step::times).sum();
		for (GearPlanner.Job job : plan.jobs()) {
			books += job.count() * job.needs().entrySet().stream().filter(need -> need.getKey().startsWith(Keys.ENCHANTED_BOOK)).mapToDouble(Map.Entry::getValue).sum();
		}
		int iron = goods.stored(stack -> stack.is(Items.IRON_INGOT)) + 9 * goods.stored(stack -> stack.is(Items.IRON_BLOCK));
		boolean spare = goods.carried(stack -> stack.is(ItemTags.ANVIL)) + goods.stored(stack -> stack.is(ItemTags.ANVIL)) > 0;
		if (books < SAFE_USES || spare || iron >= ANVIL_IRON) return;
		tell("These kits take about " + count((int) books, "anvil use", "anvil uses") + ", and an anvil breaks after 25 or so. Put a spare one or " + ANVIL_IRON + " iron ingots in your stash chest");
	}

	/** The kit may want the same piece again, and then the player should know why it does not count. */
	private void tellWhatIsKept(KitPlan plan) {
		Set<String> items = plan.lines().keySet().stream().filter(Gear.class::isInstance).map(want -> ((Gear) want).item()).collect(Collectors.toSet());
		List<String> kept = own.alike(items);
		if (!kept.isEmpty()) tell("I leave these in your bag, and they don't count for the kit: " + String.join(", ", kept) + ". If one of them is for the kit, put it in your stash chest");
	}

	private static boolean needsAnvil(KitPlan plan) {
		return plan.jobs().stream().anyMatch(job -> job.owned() && job.books() != null && job.books().xp() > 0);
	}

	/** Brings gear and books for as many pieces as fit in the bag. */
	private boolean fetchForAnvil(KitPlan plan) {
		List<Want> wants = new ArrayList<>();
		Map<String, Double> stock = new HashMap<>(tracker.stock().plain());
		Map<Gear, Integer> pieces = new HashMap<>();
		Map<String, Double> books = new HashMap<>();
		Map<String, Double> bag = new HashMap<>();
		for (Step step : plan.steps()) {
			if (step.method().kind() != Kind.COMBINE) continue;
			for (Map.Entry<String, Double> input : step.method().inputs().entrySet()) {
				if (input.getKey().equals(Keys.XP)) continue;
				double pairs = Math.min(step.times(), Math.floor(stock.getOrDefault(input.getKey(), 0.0) / input.getValue()));
				if (pairs >= 1) books.merge(input.getKey(), pairs * input.getValue(), Double::sum);
			}
		}
		noRoom = false;
		int left = CROWDED - 2;
		// A tight fit is better than none.
		for (int spare : new int[] {usesPanes ? ROOM_FOR_PANES : CROWDED + 1, 1}) {
			int room = hands.freeSlots() - spare;
			left = Math.min(left, spare);
			for (GearPlanner.Job job : plan.jobs()) {
				if (job.books() == null || !job.owned()) continue;
				int carried = goods.carried(goods.want(job.start(), 1).item());
				for (int i = 0; i < job.count(); i++) {
					if (job.needs().entrySet().stream().anyMatch(need -> !need.getKey().equals(Keys.XP) && stock.getOrDefault(need.getKey(), 0.0) < need.getValue())) break;
					// Only what is not in the bag yet takes room.
					double slots = i < carried ? 0 : 1;
					for (Map.Entry<String, Double> need : job.needs().entrySet()) {
						if (need.getKey().equals(Keys.XP)) continue;
						slots += Math.max(0, need.getValue() - bag.computeIfAbsent(need.getKey(), key -> (double) goods.carried(goods.want(key, 1).item())));
					}
					if (slots > room) {
						noRoom = true;
						break;
					}
					room -= (int) slots;
					job.needs().forEach((key, count) -> {
						stock.merge(key, -count, Double::sum);
						if (key.equals(Keys.XP)) return;
						books.merge(key, count, Double::sum);
						bag.merge(key, -count, (there, less) -> Math.max(0, there + less));
					});
					pieces.merge(job.start(), 1, Integer::sum);
				}
			}
			if (!pieces.isEmpty()) break;
		}
		boolean isMore = noRoom;
		noRoom &= pieces.isEmpty();
		pieces.forEach((piece, count) -> wants.add(goods.want(piece, count)));
		books.forEach((key, count) -> wants.add(goods.want(key, count)));
		// What is not in a chest here can't be brought, but the rest can.
		List<Want> there = wants.stream().filter(want -> canFetch(List.of(want))).toList();
		if (there.stream().allMatch(want -> goods.carried(want.item()) >= want.count())) return false;
		int slots = there.stream().mapToInt(want -> Math.max(0, want.count() - goods.carried(want.item()))).sum();
		if ((isMore || hands.freeSlots() - slots < left) && hands.freeSlots() <= CROWDED + 2 && putAway()) return true;
		// What did not fit comes along the next time.
		broughtGear = true;
		return fetch("Gear", there, left);
	}

	/** @param levels what the next step of each piece costs, cheapest first */
	private boolean farm(List<Integer> levels) {
		int goal = goal(levels);
		if (!places.containsKey(Spot.XP_FARM)) {
			needsYou.add("Level " + levels.getFirst() + " is needed for the anvil. Show me your XP farm, or get the levels yourself");
			return false;
		}
		if (isBlocked("farm")) return false;
		Want potions = goods.want(INFESTATION, INFESTATION_POTIONS);
		int there = goods.stored(potions.item());
		if (goods.carried(potions.item()) == 0 && there > 0 && fetch("XP", List.of(new Want(potions.name(), potions.item(), Math.min(there, INFESTATION_POTIONS))), 1)) return true;
		XpFarm farm = new XpFarm(places.get(Spot.XP_FARM), goal);
		if (goods.carried(potions.item()) > 0 && wantsPotions) {
			wantsPotions = false;
			alsoNeed();
		}
		start("XP", "farm", farm, outcome -> {
			if (farm.rate() > 0) xpRate = farm.rate();
			calmAt = ticks + CALM_TICKS;
			if (!outcome.result().equals(XpFarm.NO_POTIONS)) return;
			// Once there are some the farm goes on.
			if (!askedForPotions) blocked.remove("farm");
			wantsPotions = askedForPotions = true;
			alsoNeed();
		});
		return true;
	}

	/** Levels cost more and more points, so it takes along only what saves more walking than it costs. */
	private int goal(List<Integer> levels) {
		BlockPos anvil = workbench.find(Station.ANVIL);
		double walk = anvil == null ? 0 : 2 * Math.sqrt(anvil.distSqr(places.containsKey(Spot.XP_FARM) ? pos(Spot.XP_FARM) : anvil)) / WALK_SPEED;
		double worth = (walk + TRIP_SECONDS) * xpRate;
		int goal = levels.getFirst();
		for (int next : levels.subList(1, levels.size())) {
			int extra = Anvil.xpForLevel(goal + next) - Anvil.xpForLevel(goal) - Anvil.xpForLevel(next);
			if (extra > worth) break;
			goal += next;
		}
		return goal;
	}

	// The end

	private void finish() {
		KitPlan plan = tracker.plan();
		if (usesPanes && panes.bank(0)) return;
		if (goods.carried(this::isFinished) > 0 && (places.containsKey(Spot.STASH) ? store(Spot.STASH, "finished gear", this::isFinished) : !depot.chests().isEmpty() && storeGoods("finished gear", this::isFinished))) return;
		int wanted = tracker.kit().wanted;
		if (plan.complete() >= wanted) {
			needsYou.clear();
			over(true, wanted == 1 ? "your kit is ready" : "all " + wanted + " kits are ready");
			return;
		}
		listMissing(plan);
		needsYou.forEach(line -> tell("Needs you: " + line));
		over(true, plan.complete() + " of " + count(wanted, "kit", "kits") + " ready. " + (needsYou.isEmpty() ? "Nothing is left that I can do right now" : "The rest needs you, see the menu"));
	}

	/** What nobody here sells and no job gets. */
	private void listMissing(KitPlan plan) {
		for (Step step : plan.steps()) {
			if (step.method().kind() != Kind.GATHER || step.output().equals(Keys.XP) || step.output().equals(Keys.EMERALD) || step.method().inputs().containsKey(BOOKSHELF) || isLog(step.output())) continue;
			needsYou.add((int) Math.ceil(step.missing()) + " " + goods.want(step.output(), 1).name() + ": " + (step.output().startsWith(Keys.ENCHANTED_BOOK) ? "no villager here sells it" : step.method().how().toLowerCase(java.util.Locale.ROOT)));
		}
		plan.jobs().stream().filter(job -> job.books() == null).forEach(job -> needsYou.add(Things.name(job.want().item(), tracker.registries()) + " can't get all of its enchantments on an anvil"));
		sellers.leftOut().values().forEach(needsYou::add);
		blocked.forEach((key, why) -> {
			if (isBlockedNow(why)) needsYou.add(why.reason());
		});
	}
}
