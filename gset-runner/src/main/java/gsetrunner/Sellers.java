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
import kittracker.plan.Planner.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;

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

	private final Tracker tracker;
	private final BlockPos middle;
	private final int range;
	private final String dimension = Minecraft.getInstance().level.dimension().identifier().toString();
	/** Those that can't be used, with the reason. */
	private final Map<UUID, String> out = new HashMap<>();
	/** Those to leave alone for a while. */
	private final Predicate<UUID> resting;

	Sellers(Tracker tracker, BlockPos middle, int range, Predicate<UUID> resting) {
		this.resting = resting;
		this.tracker = tracker;
		this.middle = middle;
		this.range = range;
	}

	static String who(Trader trader) {
		return "the " + trader.displayName().toLowerCase(java.util.Locale.ROOT) + " at " + trader.pos.toShortString();
	}

	/** Lets the plan use only the villagers here. */
	void tellPlan() {
		tracker.tradeOnlyWith(this::isUsable);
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

	Stream<Trader> all() {
		return tracker.traders().all().stream().filter(this::isUsable);
	}

	/** The nearest villager whose trades are not known, or have changed since, or null. */
	Villager unknown(Predicate<UUID> skip) {
		Minecraft client = Minecraft.getInstance();
		return client.level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(middle).inflate(range), villager -> {
			var data = villager.getVillagerData();
			if (!villager.isAlive() || villager.isBaby() || villager.isSleeping() || data.profession().is(VillagerProfession.NONE) || data.profession().is(VillagerProfession.NITWIT)) return false;
			if (!villager.blockPosition().closerThan(middle, range) || out.containsKey(villager.getUUID()) || skip.test(villager.getUUID())) return false;
			Trader known = tracker.traders().get(villager.getUUID());
			return known == null || data.level() > known.level || !data.profession().unwrapKey().map(key -> key.identifier().toString()).orElse("").equals(known.profession);
		}).stream().min(Comparator.comparingDouble(client.player::distanceToSqr)).orElse(null);
	}

	/** Everyone with a trade for this step, cheapest first and then the nearest. */
	List<Seller> forStep(Step step) {
		return all().flatMap(trader -> trader.offers.stream().filter(offer -> tracker.wants(step, offer)).map(offer -> new Seller(trader, offer)))
				.sorted(Comparator.comparingDouble((Seller seller) -> seller.price()).thenComparingDouble(seller -> seller.pos().distToCenterSqr(Minecraft.getInstance().player.position()))).toList();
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
		return all().filter(trader -> !resting.test(trader.id)).flatMap(trader -> trader.offers.stream().filter(other -> !other.paysEmeralds() && Offer.key(other.gives()).equals(key) && other.cost().is(offer.cost().getItem()) && !trader.soldOut(other)))
				.noneMatch(other -> (double) other.cost().getCount() / other.gives().getCount() < price - SAME);
	}
}
