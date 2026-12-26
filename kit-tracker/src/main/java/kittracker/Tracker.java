package kittracker;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.stream.Stream;
import kittracker.plan.Anvil;
import kittracker.plan.Deal;
import kittracker.plan.GameData;
import kittracker.plan.Gear;
import kittracker.plan.Keys;
import kittracker.plan.KitPlan;
import kittracker.plan.Method;
import kittracker.plan.Methods;
import kittracker.plan.Planner;
import kittracker.plan.Planner.Step;
import kittracker.plan.Stock;
import kittracker.plan.Thing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;

/** Everything the mod knows while connected: kits, storage and the current plan. */
public final class Tracker {
	private static final String STICK = "minecraft:stick";

	private record Data(GameData game, Methods cured, Methods uncured) {
		static Data load() {
			GameData game = GameData.load();
			return new Data(game, new Methods(game, true), new Methods(game, false));
		}
	}

	private final Minecraft client = Minecraft.getInstance();
	private final CompletableFuture<Data> data = CompletableFuture.supplyAsync(Data::load, Util.backgroundExecutor());
	private RegistryAccess registries;
	private Settings settings;
	private Storage storage;
	private Traders traders;
	private final Highlights highlights = new Highlights(this);
	private final TraderWatcher traderWatcher = new TraderWatcher(this);
	private final Schematics schematics = new Schematics(this);

	private KitPlan plan;
	/** Boxes in storage that hold a whole kit. */
	private List<Things.Box> storedKits = List.of();
	private Locks locks;
	private int packed;
	private Stock stock;
	/** The stock before adding the boxes of packed kits, to notice changes. */
	private Stock counted;
	private int plannedStorage;
	private int plannedTraders;
	private boolean outdated;
	/** Which villagers the plan may use, or null for what the settings say. */
	private Predicate<Trader> sellers;
	/** Villagers whose trades are only a guess so far. */
	private List<Trader> likely = List.of();
	private Map<String, Double> extra = Map.of();
	/** Stacks in the bag that the player keeps. */
	private Predicate<ItemStack> kept = stack -> false;
	/** Which places a mod that does all of it can get to, or null to count on everything. */
	private Predicate<Place> reach;
	/** How many sticks an emerald takes on average, or 0 for the best price there is. */
	private int stickPrice;
	/** Seconds for one emerald, or 0 as long as things are sold for them. */
	private double emeraldSeconds;
	/** Methods with the trades of known villagers, and which version of them. */
	private Methods real;
	private int realVersion;

	void join(RegistryAccess registries) {
		this.registries = registries;
		settings = Settings.load(registries);
		storage = new Storage(serverName(), registries);
		traders = new Traders(serverName(), registries);
		locks = new Locks(settings, SaveFiles.FOLDER.resolve("locks").resolve(serverName() + ".json"), () -> outdated = true);
		plan = null;
		real = null;
		sellers = null;
		likely = List.of();
		extra = Map.of();
		emeraldSeconds = stickPrice = 0;
		reach(null);
		keep(null);
	}

	/** Keeps the last plan, because a screen may be drawn once more after a kick. */
	void leave() {
		traderWatcher.finish();
		highlights.clear();
		storage = null;
		traders = null;
		locks = null;
	}

	private String serverName() {
		String name;
		if (client.getSingleplayerServer() != null) {
			Path world = client.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
			name = "world_" + world.getFileName();
		} else {
			ServerData server = client.getCurrentServer();
			name = server == null ? "unknown" : server.isRealm() ? "realm_" + server.name : server.ip.toLowerCase(Locale.ROOT);
		}
		return name.replaceAll("[^a-zA-Z0-9._-]", "_");
	}

	public Settings settings() {
		return settings;
	}

	/** Null when not connected. */
	public Storage storage() {
		return storage;
	}

	/** Null when not connected. */
	public Traders traders() {
		return traders;
	}

	/** Null when not connected. */
	public Locks locks() {
		return locks;
	}

	public Highlights highlights() {
		return highlights;
	}

	public Schematics schematics() {
		return schematics;
	}

	/** Call before opening a villager with code, because only real clicks are noticed otherwise. */
	public void expectTrades(Entity villager) {
		traderWatcher.expect(villager);
	}

	public GameData game() {
		return data.join().game();
	}

	public Kit kit() {
		return settings.kit();
	}

	public Methods methods() {
		Data loaded = data.join();
		if (usesRealTrades()) {
			if (real == null || realVersion != traders.version()) {
				realVersion = traders.version();
				real = new Methods(loaded.game(), Stream.concat(traders.all().stream().filter(trader -> sellers == null || sellers.test(trader)), likely.stream()).flatMap(Trader::deals).map(this::withStickPrice).toList(), sellers != null, sellers == null ? 0 : emeraldSeconds);
			}
			return real;
		}
		return settings.cured ? loaded.cured() : loaded.uncured();
	}

	/** Whether the plan knows only trades that villagers the player has opened really offer. */
	public boolean usesRealTrades() {
		return traders != null && (sellers != null || settings.realTrades && !traders.all().isEmpty());
	}

	/** Plans for a mod that does all of it, only with these villagers and their real prices. Null plans for the player again. */
	public void tradeOnlyWith(Predicate<Trader> sellers) {
		tradeOnlyWith(sellers, List.of());
	}

	/** @param likely villagers that nobody has opened yet, with the trades they probably have */
	public void tradeOnlyWith(Predicate<Trader> sellers, List<Trader> likely) {
		this.sellers = sellers;
		this.likely = List.copyOf(likely);
		if (sellers == null) stickPrice = 0;
		real = null;
		outdated = true;
	}

	/**
	 * Has the plan sell nothing, because the mod that does all of it gets emeralds in a way of its own.
	 *
	 * @param seconds how long that takes for one emerald, or 0 to sell things again
	 */
	public void expectEmeralds(double seconds) {
		if (emeraldSeconds == seconds) return;
		emeraldSeconds = seconds;
		real = null;
		outdated = true;
	}

	/** Has the plan count on this many sticks for an emerald, because the price goes up while many are sold. */
	public void expectStickPrice(int sticks) {
		if (stickPrice == sticks) return;
		stickPrice = sticks;
		real = null;
		outdated = true;
	}

	private Deal withStickPrice(Deal deal) {
		if (stickPrice == 0 || !deal.output().equals(Keys.EMERALD) || !deal.inputs().keySet().equals(Set.of(STICK))) return deal;
		return new Deal(deal.output(), deal.count(), Map.of(STICK, stickPrice * deal.count()), deal.villager(), deal.perRestock());
	}

	/** Adds things to the plan that are not part of a kit, such as an anvil. Replaces what was added before. */
	public void alsoNeed(Map<String, Double> things) {
		if (extra.equals(things)) return;
		extra = Map.copyOf(things);
		outdated = true;
	}

	/**
	 * Plans only with what lies loose in these places and in the bag. What is somewhere else, or in a shulker box, only
	 * counts if the kits need nothing more done to it. Null counts everything again.
	 */
	public void reach(Predicate<Place> reach) {
		this.reach = reach;
		outdated = true;
	}

	/** Plans without these stacks in the bag, because the player needs them, such as the axe in use. Null counts everything again. */
	public void keep(Predicate<ItemStack> kept) {
		this.kept = kept == null ? stack -> false : kept;
		outdated = true;
	}

	/** Whether this stack in the bag is not for the kits, because it is locked or a mod said so. */
	public boolean isKept(ItemStack stack) {
		return kept.test(stack) || locks != null && locks.holds(stack);
	}

	public RegistryAccess registries() {
		return registries;
	}

	/** Saves the settings and plans again. */
	public void changed() {
		real = null;
		settings.save(registries);
		outdated = true;
	}

	/** The plan for the current kit. Call {@link #refresh} first. */
	public KitPlan plan() {
		return plan;
	}

	/** What one more kit takes for somebody who has nothing yet. */
	public KitPlan planFromNothing() {
		return KitPlan.make(kit().contents(), 1, Map.of(), new Stock(), data.join().game(), methods(), settings.methods);
	}

	/** Kits already packed in a shulker box or bundle of their own. */
	public int packed() {
		return packed;
	}

	/** Ways to get one item, quickest first, with rough seconds each including materials. */
	public Map<Method, Double> waysToGet(String item) {
		return new Planner(methods(), settings.methods).secondsEach(item);
	}

	/** Everything the plan can use. */
	public Stock stock() {
		return stock;
	}

	/** Plans again if anything changed. Quick, but not meant for every frame. */
	public void refresh() {
		Stock now = reach == null ? everything() : inReach();
		now.add(new Thing.Plain(Keys.XP), xp(client.player));
		if (plan != null && !outdated && plannedStorage == storage.version() && (!usesRealTrades() || plannedTraders == traders.version()) && now.equals(counted)) return;

		GameData game = data.join().game();
		Map<Thing, Integer> contents = kit().contents();
		Predicate<Things.Box> holdsKit = box -> !contents.isEmpty() && KitPlan.holdsKit(contents, box.contents(), game, methods());
		if (plan == null || outdated || plannedStorage != storage.version()) storedKits = storage.countedBoxes().filter(holdsKit).toList();
		counted = now;
		plannedStorage = storage.version();
		plannedTraders = traders.version();
		outdated = false;
		List<Things.Box> packedBoxes = Stream.concat(storedKits.stream(), Things.boxes(carried()).stream().filter(holdsKit)).toList();
		packed = packedBoxes.size();

		// A full box is no spare box, but the box of a packed kit is the one that kit needs.
		stock = new Stock();
		stock.addAll(counted);
		for (Things.Box box : packedBoxes) stock.add(box.box(), 1);
		plan = KitPlan.make(contents, kit().wanted, extra, stock, game, methods(), settings.methods);
	}

	private Stock everything() {
		Stock all = new Stock();
		all.addAll(storage.stock());
		Things.count(carried(), all);
		return all;
	}

	private Stock inReach() {
		Stock now = new Stock();
		Things.count(client.player.getInventory().getNonEquipmentItems().stream().filter(stack -> !isKept(stack) && Things.inside(stack).findAny().isEmpty()), now);
		Things.boxes(carried()).forEach(box -> addPacked(box.contents(), now));
		ItemStack offhand = client.player.getOffhandItem();
		if (!offhand.isEmpty() && !isKept(offhand) && Things.inside(offhand).findAny().isEmpty()) {
			Stock held = new Stock();
			Things.count(Stream.of(offhand), held);
			addFinished(held, now);
		}
		for (Place place : storage.places()) {
			if (!place.counted) continue;
			if (reach.test(place)) now.addAll(place.loose());
			else addFinished(place.loose(), now);
			place.boxes().forEach(box -> addPacked(box.contents(), now));
		}
		return now;
	}

	/** All of a packed kit, or else what is finished. */
	private void addPacked(Stock box, Stock into) {
		Map<Thing, Integer> contents = kit().contents();
		if (!contents.isEmpty() && KitPlan.holdsKit(contents, box, data.join().game(), methods())) into.addAll(box);
		else addFinished(box, into);
	}

	/** Only the things that are just as a kit wants them. Emeralds and other material are for using up, so somebody has to get to them. */
	private void addFinished(Stock from, Stock into) {
		Set<String> items = new HashSet<>();
		List<Gear> pieces = new ArrayList<>();
		for (Thing want : kit().contents().keySet()) {
			switch (want) {
				case Thing.Plain(String key) -> items.addAll(Keys.isChoice(key) ? methods().members(key) : List.of(key));
				case Gear piece -> pieces.add(piece);
			}
		}
		items.remove(Keys.EMERALD);
		from.plain().forEach((item, count) -> {
			if (items.contains(item)) into.plain().merge(item, count, Double::sum);
		});
		from.gear().forEach((piece, count) -> {
			if (!piece.isBook() && pieces.stream().anyMatch(piece::covers)) into.gear().merge(piece, count, Integer::sum);
		});
	}

	/** How much of this there is that a mod that does all of it can't get to, because it is in a box, in an ender chest or far away. */
	public int outOfReach(String key) {
		if (reach == null) return 0;
		return (int) Math.round(everything().plain().getOrDefault(key, 0.0) - inReach().plain().getOrDefault(key, 0.0));
	}

	/** How often the plan wants to do this trade, or 0. */
	public int timesWanted(Offer offer) {
		if (plan == null) return 0;
		return plan.steps().stream().filter(step -> wants(step, offer)).findFirst().map(step -> (int) Math.ceil(step.missing() / offer.gives().getCount())).orElse(0);
	}

	/** Whether this trade does this step. */
	public boolean wants(Step step, Offer offer) {
		return switch (step.method().kind()) {
			case SELL -> offer.paysEmeralds() && step.method().inputs().containsKey(Offer.key(offer.cost()));
			case BUY -> offer.cost().is(Items.EMERALD) && step.output().equals(Offer.key(offer.gives()));
			default -> false;
		};
	}

	/** What a bottle turns into, or null if these do not brew. */
	public String brew(String bottle, String ingredient) {
		Method method = methods().brew(bottle, ingredient);
		return method == null ? null : method.output();
	}

	/** What a stand holds, with anything it is brewing already done, because it will be by the time the player is back. */
	List<ItemStack> afterBrewing(BrewingStandMenu menu) {
		List<ItemStack> items = new ArrayList<>();
		for (int slot = 0; slot < 5; slot++) items.add(menu.getSlot(slot).getItem().copy());
		ItemStack ingredient = items.get(3);
		if (!ingredient.isEmpty() && (menu.getFuel() > 0 || !items.get(4).isEmpty())) {
			boolean brews = false;
			for (int slot = 0; slot < 3; slot++) {
				String result = items.get(slot).isEmpty() ? null : brew(Offer.key(items.get(slot)), Offer.key(ingredient));
				if (result == null) continue;
				items.set(slot, Things.icon(result, registries));
				brews = true;
			}
			if (brews) ingredient.shrink(1);
		}
		items.removeIf(ItemStack::isEmpty);
		return items;
	}

	private Stream<ItemStack> carried() {
		if (!settings.countInventory) return Stream.empty();
		return Stream.concat(client.player.getInventory().getNonEquipmentItems().stream(), Stream.of(client.player.getOffhandItem())).filter(stack -> !isKept(stack));
	}

	/** XP points, worked out from the level because the game's own total does not go down when spent. */
	public static int xp(LocalPlayer player) {
		return Anvil.xpForLevel(player.experienceLevel) + Math.round(player.experienceProgress * player.getXpNeededForNextLevel());
	}

	/** Where something is, most first, as lines such as "64 in Chest at 10, 64, -20". */
	public List<String> whereIs(Thing thing) {
		record Found(int count, String text) {}
		Stock inventory = new Stock();
		Things.count(carried(), inventory);
		Stream<Found> places = storage.places().stream().filter(place -> place.counted)
				.map(place -> new Found(amount(thing, place.stock()), place.displayName() + (place.isEnderChest() ? "" : " at " + place.pos.toShortString())));
		return Stream.concat(Stream.of(new Found(amount(thing, inventory), "your inventory")), places)
				.filter(found -> found.count() > 0)
				.sorted((a, b) -> b.count() - a.count())
				.map(found -> found.count() + " in " + found.text()).toList();
	}

	private int amount(Thing thing, Stock in) {
		return switch (thing) {
			case Thing.Plain(String key) -> (int) (Keys.isChoice(key) ? methods().members(key) : List.of(key)).stream()
					.mapToDouble(item -> in.plain().getOrDefault(item, 0.0)).sum();
			case Gear want -> in.gear().entrySet().stream().filter(entry -> entry.getKey().covers(want)).mapToInt(Map.Entry::getValue).sum();
		};
	}
}
