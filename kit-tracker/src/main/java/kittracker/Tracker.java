package kittracker;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.stream.Stream;
import kittracker.plan.Anvil;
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
	private int packed;
	private Stock stock;
	/** The stock before adding the boxes of packed kits, to notice changes. */
	private Stock counted;
	private int plannedStorage;
	private boolean outdated;

	void join(RegistryAccess registries) {
		this.registries = registries;
		settings = Settings.load(registries);
		storage = new Storage(serverName(), registries);
		traders = new Traders(serverName(), registries);
		plan = null;
	}

	/** Keeps the last plan, because a screen may be drawn once more after a kick. */
	void leave() {
		traderWatcher.finish();
		highlights.clear();
		storage = null;
		traders = null;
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
		return settings.cured ? loaded.cured() : loaded.uncured();
	}

	public RegistryAccess registries() {
		return registries;
	}

	/** Saves the settings and plans again. */
	public void changed() {
		settings.save(registries);
		outdated = true;
	}

	/** The plan for the current kit. Call {@link #refresh} first. */
	public KitPlan plan() {
		return plan;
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
		Stock now = new Stock();
		now.addAll(storage.stock());
		Things.count(carried(), now);
		now.add(new Thing.Plain(Keys.XP), xp(client.player));
		if (plan != null && !outdated && plannedStorage == storage.version() && now.equals(counted)) return;

		GameData game = data.join().game();
		Map<Thing, Integer> contents = kit().contents();
		Predicate<Things.Box> holdsKit = box -> !contents.isEmpty() && KitPlan.holdsKit(contents, box.contents(), game, methods());
		if (plan == null || outdated || plannedStorage != storage.version()) storedKits = storage.countedBoxes().filter(holdsKit).toList();
		counted = now;
		plannedStorage = storage.version();
		outdated = false;
		List<Things.Box> packedBoxes = Stream.concat(storedKits.stream(), Things.boxes(carried()).stream().filter(holdsKit)).toList();
		packed = packedBoxes.size();

		// A full box is no spare box, but the box of a packed kit is the one that kit needs.
		stock = new Stock();
		stock.addAll(counted);
		for (Things.Box box : packedBoxes) stock.add(box.box(), 1);
		plan = KitPlan.make(contents, kit().wanted, stock, game, methods(), settings.methods);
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
		return Stream.concat(client.player.getInventory().getNonEquipmentItems().stream(), Stream.of(client.player.getOffhandItem()));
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
