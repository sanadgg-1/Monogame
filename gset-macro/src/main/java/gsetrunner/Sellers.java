package gsetrunner;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import kitautopilot.Autopilot;
import kittracker.Offer;
import kittracker.Trader;
import kittracker.Tracker;
import kittracker.plan.Method.Kind;
import kittracker.plan.Planner.Step;
import kittracker.plan.Price;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/** The villagers of the hall: who sells what for how much, and who can't be used. */
final class Sellers {
	/** A villager and the trade it is wanted for. */
	record Seller(Trader trader, Offer offer) {
		/** What one item costs, or how many it takes for one emerald. */
		double price() {
			return (double) offer.cost().getCount() / offer.gives().getCount();
		}

		BlockPos pos() {
			return trader.pos;
		}

		/** Such as "the librarian at 10, 64, -20". */
		String who() {
			return Sellers.who(trader);
		}
	}

	private static final double SAME = 1e-6;
	/** Someone who asks for more than this many times the lowest price has to wait until the cheap one is back. */
	private static final double MUCH_MORE = 2;

	private static final String FLETCHER = "minecraft:fletcher";
	/** Villagers restock twice in a day of twenty minutes. */
	private static final double RESTOCK_SECONDS = 600;
	/** Until somebody has looked, a fletcher gives an emerald for this many sticks, 16 times. */
	static final int USUAL_STICKS = 32;
	private static final int USUAL_USES = 16;
	private static final Price USUAL_PRICE = new Price(USUAL_STICKS, 0, 0.05F, 0, 64);

	private final Tracker tracker;
	private final BlockPos middle;
	private final int range;
	private final String dimension = Minecraft.getInstance().level.dimension().identifier().toString();
	/** Those that can't be used, with the reason. */
	private final Map<UUID, String> out = new HashMap<>();
	/** Fletchers whose trades nobody has opened yet. */
	private final Map<UUID, Trader> likely = new HashMap<>();
	/** Whether the plan may only count on villagers that were seen here. */
	private boolean seen;
	/** Who has to be opened. The rest does not matter for what is done here. */
	private final Predicate<Villager> matters;
	/** Those to leave alone for a while. */
	private final Predicate<UUID> resting;

	/** @param matters which villagers have a trade that is wanted here @param resting those to leave alone for a while */
	Sellers(Tracker tracker, BlockPos middle, int range, Predicate<Villager> matters, Predicate<UUID> resting) {
		this.matters = matters;
		this.resting = resting;
		this.tracker = tracker;
		this.middle = middle;
		this.range = range;
	}

	static String who(Trader trader) {
		return "the " + trader.displayName().toLowerCase(java.util.Locale.ROOT) + " at " + trader.pos.toShortString();
	}

	/** Lets the plan use only the villagers here, or usual ones and prices as long as nobody was seen. */
	void tellPlan() {
		tracker.tradeOnlyWith(seen ? this::isUsable : null, likely.values().stream().filter(this::isUsable).toList());
	}

	/** Whether the trades of anyone here are known from today or earlier. */
	boolean knowsAnyone() {
		return tracker.traders().all().stream().anyMatch(this::isUsable);
	}

	/** Looks who is there now. @param been whether the player has been here in this run */
	void look(boolean been) {
		boolean changed = likely.keySet().removeIf(id -> tracker.traders().get(id) != null || out.containsKey(id));
		for (Villager villager : nearby()) {
			if (!isFletcher(villager) || tracker.traders().get(villager.getUUID()) != null || out.containsKey(villager.getUUID())) continue;
			Trader before = likely.get(villager.getUUID());
			if (before != null) {
				before.pos = villager.blockPosition();
				continue;
			}
			Offer sticks = new Offer(new ItemStack(Items.STICK, USUAL_STICKS), ItemStack.EMPTY, new ItemStack(Items.EMERALD), 0, USUAL_USES, USUAL_PRICE);
			likely.put(villager.getUUID(), Trader.likely(villager.getUUID(), dimension, villager.blockPosition(), FLETCHER, villager.getVillagerData().level(), List.of(sticks)));
			changed = true;
		}
		boolean now = been || knowsAnyone();
		if (!changed && now == seen) return;
		seen = now;
		tellPlan();
	}

	/** Whether its trades are only a guess so far. */
	boolean isLikely(Trader trader) {
		return likely.containsKey(trader.id);
	}

	/** Whether it may sell glass or buy panes. */
	static boolean isForPanes(Villager villager) {
		var profession = villager.getVillagerData().profession();
		return profession.is(VillagerProfession.LIBRARIAN) || profession.is(VillagerProfession.CARTOGRAPHER);
	}

	private static boolean isFletcher(Villager villager) {
		return villager.getVillagerData().profession().is(VillagerProfession.FLETCHER);
	}

	/** Grown villagers with a job in the hall. */
	private List<Villager> nearby() {
		return nearby(middle, range).stream().filter(matters).toList();
	}

	static List<Villager> nearby(BlockPos middle, int range) {
		return Minecraft.getInstance().level.getEntitiesOfClass(Villager.class, new AABB(middle).inflate(range), villager -> {
			var profession = villager.getVillagerData().profession();
			return villager.isAlive() && !villager.isBaby() && !profession.is(VillagerProfession.NONE) && !profession.is(VillagerProfession.NITWIT) && villager.blockPosition().closerThan(middle, range);
		});
	}

	private boolean isUsable(Trader trader) {
		return trader.dimension.equals(dimension) && trader.pos.closerThan(middle, range + 4) && !out.containsKey(trader.id);
	}

	void leaveOut(UUID id, String reason) {
		out.put(id, reason);
		tellPlan();
	}

	Map<UUID, String> leftOut() {
		return out;
	}

	/** Counts on everyone again. */
	void letBackIn() {
		out.clear();
		tellPlan();
	}

	Stream<Trader> all() {
		return Stream.concat(tracker.traders().all().stream(), likely.values().stream()).filter(this::isUsable);
	}

	/** How many villagers were opened, of how many that work here. */
	record Count(int known, int all) {}

	Count count() {
		List<Villager> here = nearby().stream().filter(villager -> !out.containsKey(villager.getUUID())).toList();
		return new Count((int) here.stream().filter(villager -> isKnown(tracker, villager)).count(), here.size());
	}

	/** Whether its trades were open since it last changed. */
	static boolean isKnown(Tracker tracker, Villager villager) {
		Trader known = tracker.traders().get(villager.getUUID());
		return known != null && villager.getVillagerData().level() <= known.level && profession(villager).equals(known.profession);
	}

	static String profession(Villager villager) {
		return villager.getVillagerData().profession().unwrapKey().map(key -> key.identifier().toString()).orElse("");
	}

	/** The nearest villager whose trades are not known, or have changed since, or null. */
	Villager unknown(Predicate<UUID> skip) {
		return nearby().stream().filter(villager -> !villager.isSleeping() && !out.containsKey(villager.getUUID()) && !skip.test(villager.getUUID()) && !isKnown(tracker, villager))
				.min(Comparator.comparingDouble(Minecraft.getInstance().player::distanceToSqr)).orElse(null);
	}

	/** How many can't be opened before the morning. */
	int sleeping() {
		return (int) nearby().stream().filter(villager -> villager.isSleeping() && !isKnown(tracker, villager)).count();
	}

	/** What it looks like by now, if they had time to restock since somebody looked. */
	private static Offer expected(Trader trader, Offer offer) {
		return offer.uses() > 0 && trader.restocksIn() == 0 ? offer.restocked() : offer;
	}

	/** What all the trades of this step cost together. Villagers who sold out ask for more afterwards. */
	double total(Step step) {
		return Price.total(forStep(step).stream().map(seller -> new Price.Trade(seller.offer().price(), seller.offer().uses(), seller.offer().maxUses())).toList(), (int) Math.ceil(step.times() - SAME));
	}

	/** Everyone with a trade for this step, cheapest first and then the nearest. */
	List<Seller> forStep(Step step) {
		return all().flatMap(trader -> trader.offers.stream().filter(offer -> tracker.wants(step, offer)).map(offer -> new Seller(trader, expected(trader, offer))))
				.sorted(Comparator.comparingDouble((Seller seller) -> seller.price()).thenComparingDouble(seller -> seller.pos().distToCenterSqr(Minecraft.getInstance().player.position()))).toList();
	}

	/** How many of the trades of this step the villagers do before they have to restock. */
	private int stock(List<Seller> sellers) {
		return sellers.stream().mapToInt(seller -> seller.offer().maxUses()).sum();
	}

	/** Seconds in which the villagers restock often enough for this step, if they had sold everything before. */
	double secondsToTrade(Step step) {
		if (step.method().kind() != Kind.BUY && step.method().kind() != Kind.SELL) return 0;
		int stock = stock(forStep(step));
		return stock == 0 ? 0 : step.times() / stock * RESTOCK_SECONDS;
	}

	/** Seconds until the last trade of this step can be done, with what they have right now. */
	double secondsUntilTraded(Step step) {
		if (step.method().kind() != Kind.BUY && step.method().kind() != Kind.SELL) return 0;
		List<Seller> sellers = forStep(step);
		int stock = stock(sellers);
		double missing = step.times() - sellers.stream().mapToInt(seller -> seller.trader().restocksIn() > 0 ? Math.max(0, seller.offer().maxUses() - seller.offer().uses()) : seller.offer().maxUses()).sum();
		if (stock == 0 || missing <= 0) return 0;
		int next = sellers.stream().filter(seller -> seller.trader().soldOut(seller.offer())).mapToInt(seller -> seller.trader().restocksIn()).min().orElse((int) RESTOCK_SECONDS * 20);
		return next / 20.0 + (Math.ceil(missing / stock) - 1) * RESTOCK_SECONDS;
	}

	/** Everyone who takes only the one and gives the other, cheapest first and then the nearest. */
	List<Seller> trading(Item pays, Item gives) {
		return all().flatMap(trader -> trader.offers.stream().filter(offer -> offer.cost().is(pays) && offer.extra().isEmpty() && offer.gives().is(gives)).map(offer -> new Seller(trader, expected(trader, offer))))
				.sorted(Comparator.comparingDouble((Seller seller) -> seller.price()).thenComparingDouble(seller -> seller.pos().distToCenterSqr(Minecraft.getInstance().player.position()))).toList();
	}

	/** Whether it is worth going there now. */
	boolean isOpen(Seller seller) {
		return !resting.test(seller.trader().id) && !seller.trader().soldOut(seller.offer());
	}

	/** Those from {@link #forStep} to go to now. */
	List<Seller> now(List<Seller> sellers, boolean maySpendMore) {
		if (sellers.isEmpty()) return List.of();
		double lowest = sellers.getFirst().price();
		return sellers.stream().filter(seller -> !resting.test(seller.trader().id) && !seller.trader().soldOut(seller.offer()) && (seller.offer().paysEmeralds() || !Autopilot.isTooDear(seller.price())) && (maySpendMore || seller.price() <= lowest * MUCH_MORE + SAME)).toList();
	}

	/** Whether nobody else who has it right now asks for less. The trades that are open have the last word on what they cost. */
	boolean isBest(Offer offer) {
		if (offer.paysEmeralds()) return true;
		String key = Offer.key(offer.gives());
		double price = (double) offer.cost().getCount() / offer.gives().getCount();
		return all().filter(trader -> !resting.test(trader.id)).flatMap(trader -> trader.offers.stream().filter(other -> !other.paysEmeralds() && Offer.key(other.gives()).equals(key) && other.cost().is(offer.cost().getItem()) && !trader.soldOut(other)).map(other -> expected(trader, other)))
				.noneMatch(other -> (double) other.cost().getCount() / other.gives().getCount() < price - SAME);
	}
}
