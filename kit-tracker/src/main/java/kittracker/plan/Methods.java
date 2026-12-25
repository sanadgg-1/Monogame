package kittracker.plan;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;
import kittracker.plan.Method.Kind;

/** Every known way to get every item: crafting, smelting, smithing, brewing, trading and gathering. */
public final class Methods {
	private static final double SECONDS_PER_CRAFT = 0.05;
	private static final double SECONDS_PER_SMELT = 0.15;
	private static final double SECONDS_PER_BREW = 3;
	private static final double SECONDS_PER_SMITHING = 3;
	private static final double SECONDS_PER_BUY = 1;
	private static final double SECONDS_PER_SELL = 0.5;
	private static final double SECONDS_PER_COMBINE = 5;
	/** Every combine makes the next anvil step dearer, so a book is not built up from the lowest level. */
	private static final int MOST_COMBINES = 2;

	/** What one cure plus regular trading is worth. */
	private static final int CURED_REPUTATION = 150;
	private static final List<String> LEVELS = List.of("novice", "apprentice", "journeyman", "expert", "master");
	private static final int MAX_PRICE = 64;

	private final Map<String, List<Method>> byOutput = new HashMap<>();
	/** Farms, which only the player knows whether they have. */
	private final Set<Method> onlyIfChosen = new HashSet<>();
	private final Map<String, String> usual = new HashMap<>();
	private final List<Method> brews = new ArrayList<>();
	/** What goes in each cell of a 3x3 crafting grid, row by row, with empty strings for empty cells. */
	private final Map<Method, List<String>> grids = new HashMap<>();
	private final GameData data;
	private final int reputation;
	private final boolean handsOff;
	/** Seconds that a mod takes for one emerald in a way of its own, or 0 when things are sold for them. */
	private final double emeraldSeconds;

	/** @param cured whether villagers sell at cured prices */
	public Methods(GameData data, boolean cured) {
		this.data = data;
		this.reputation = cured ? CURED_REPUTATION : 0;
		this.handsOff = false;
		this.emeraldSeconds = 0;
		data.recipes.values().forEach(this::addRecipe);
		data.trades.forEach(this::addTrade);
		addBooks();
		addRockets();
		addSources();
	}

	/** Only knows the trades that villagers really offer, at their price. */
	public Methods(GameData data, Collection<Deal> deals) {
		this(data, deals, false, 0);
	}

	/**
	 * @param handsOff whether a mod does the work, which can fell trees and trade but not hunt or farm
	 * @param emeraldSeconds how long that mod takes for an emerald in a way of its own, or 0 when things are sold for them
	 */
	public Methods(GameData data, Collection<Deal> deals, boolean handsOff, double emeraldSeconds) {
		this.data = data;
		this.reputation = 0;
		this.handsOff = handsOff;
		this.emeraldSeconds = emeraldSeconds;
		data.recipes.values().forEach(this::addRecipe);
		addDeals(deals);
		addCombines();
		addRockets();
		addSources();
	}

	/** All ways to get something, whether or not the plan would pick them itself. */
	public List<Method> of(String key) {
		return byOutput.getOrDefault(key, List.of());
	}

	boolean isFarm(Method method) {
		return onlyIfChosen.contains(method);
	}

	/** Whether nobody is there to do this. */
	boolean isLeftOver(Method method) {
		return handsOff && method.kind() == Kind.GATHER && method.inputs().isEmpty() && !method.output().equals(Keys.XP) && !(emeraldSeconds > 0 && method.output().equals(Keys.EMERALD)) && !members("#minecraft:logs").contains(method.output());
	}

	/** Method ids to use unless the player picks something else. */
	Map<String, String> usual() {
		return usual;
	}

	Set<String> outputs() {
		return byOutput.keySet();
	}

	public List<String> members(String choice) {
		return data.members(choice);
	}

	/** How to turn this bottle into something else with this ingredient, or null. */
	public Method brew(String bottle, String ingredient) {
		return brews.stream().filter(brew -> brew.inputs().containsKey(bottle) && brew.inputs().entrySet().stream()
				.anyMatch(input -> input.getValue() >= 1 && !input.getKey().equals(bottle) && (input.getKey().equals(ingredient)
						|| Keys.isChoice(input.getKey()) && members(input.getKey()).contains(ingredient)))).findFirst().orElse(null);
	}

	/** What goes in each cell of a crafting table, row by row, with empty strings for empty cells. Null if it is not crafted. */
	public List<String> grid(Method method) {
		return grids.get(method);
	}

	private void addGrid(Method method, List<String> cells) {
		List<String> grid = new ArrayList<>(cells);
		while (grid.size() < 9) grid.add("");
		grids.put(method, List.copyOf(grid));
	}

	private void add(Method method) {
		if (method.kind() == Kind.BREW) brews.add(method);
		byOutput.computeIfAbsent(method.output(), key -> new ArrayList<>()).add(method);
	}

	// Recipes

	private void addRecipe(JsonObject recipe) {
		String type = recipe.get("type").getAsString().substring("minecraft:".length());
		switch (type) {
			case "crafting_shaped" -> {
				List<String> cells = new ArrayList<>();
				JsonObject key = recipe.getAsJsonObject("key");
				for (JsonElement row : recipe.getAsJsonArray("pattern")) {
					for (char symbol : row.getAsString().toCharArray()) cells.add(symbol == ' ' ? "" : GameData.ingredient(key.get(String.valueOf(symbol))));
					while (cells.size() % 3 != 0) cells.add("");
				}
				addCraftingRecipe(recipe, cells);
			}
			case "crafting_shapeless" -> {
				List<String> cells = new ArrayList<>();
				for (JsonElement ingredient : recipe.getAsJsonArray("ingredients")) cells.add(GameData.ingredient(ingredient));
				addCraftingRecipe(recipe, cells);
			}
			case "smelting" -> {
				Map<String, Double> inputs = new LinkedHashMap<>();
				inputs.put(GameData.ingredient(recipe.get("ingredient")), 1.0);
				inputs.merge("minecraft:coal|minecraft:charcoal", 1 / 8.0, Double::sum);
				addCraft(recipe, inputs, Kind.SMELT, "Smelt", SECONDS_PER_SMELT);
			}
			case "smithing_transform" -> {
				Map<String, Double> inputs = new LinkedHashMap<>();
				for (String part : List.of("base", "addition", "template")) inputs.merge(GameData.ingredient(recipe.get(part)), 1.0, Double::sum);
				addCraft(recipe, inputs, Kind.SMITH, "Upgrade at a smithing table", SECONDS_PER_SMITHING);
			}
			case "brewing" -> addBrew(recipe);
			case "crafting_imbue" -> addTippedArrows(recipe);
			default -> { }
		}
	}

	private void addCraftingRecipe(JsonObject recipe, List<String> cells) {
		Map<String, Double> inputs = new LinkedHashMap<>();
		cells.stream().filter(cell -> !cell.isEmpty()).forEach(cell -> inputs.merge(cell, 1.0, Double::sum));
		Method method = addCraft(recipe, inputs, Kind.CRAFT, "Craft", SECONDS_PER_CRAFT);
		if (method != null) addGrid(method, cells);
	}

	/** @return the new method, or null if this recipe is no use to a plan */
	private Method addCraft(JsonObject recipe, Map<String, Double> inputs, Kind kind, String how, double seconds) {
		JsonObject result = recipe.getAsJsonObject("result");
		if (result.has("components")) return null;
		String output = result.get("id").getAsString();
		double count = result.has("count") ? result.get("count").getAsDouble() : 1;
		// Copying a smithing template takes one and gives two, so it really makes one.
		Double putBack = inputs.remove(output);
		if (putBack != null) {
			count -= putBack;
			how = "Copy one you have";
		}
		if (count <= 0) return null;
		Method method = new Method(kind, output, count, inputs, seconds, how, 0);
		add(method);
		return method;
	}

	private void addBrew(JsonObject recipe) {
		JsonObject input = recipe.getAsJsonObject("input");
		JsonObject output = recipe.getAsJsonObject("output");
		if (!input.has("potion_contents")) return;
		String from = Keys.potion(input.get("item").getAsString(), input.getAsJsonObject("potion_contents").get("potions").getAsString());
		String to = Keys.potion(output.get("id").getAsString(),
				output.getAsJsonObject("components").getAsJsonObject("minecraft:potion_contents").get("potion").getAsString());
		Map<String, Double> inputs = new LinkedHashMap<>();
		inputs.put(from, 3.0);
		inputs.merge(GameData.ingredient(recipe.getAsJsonObject("reagent").get("item")), 1.0, Double::sum);
		// One blaze powder fuels 20 brews.
		inputs.merge("minecraft:blaze_powder", 1 / 20.0, Double::sum);
		add(new Method(Kind.BREW, to, 3, inputs, SECONDS_PER_BREW, "Brew", 0));
	}

	private void addTippedArrows(JsonObject recipe) {
		String source = recipe.get("source").getAsString();
		JsonObject result = recipe.getAsJsonObject("result");
		data.recipes.values().stream()
				.filter(brew -> brew.get("type").getAsString().equals("minecraft:brewing"))
				.map(brew -> brew.getAsJsonObject("output"))
				.filter(output -> output.get("id").getAsString().equals(source))
				.map(output -> output.getAsJsonObject("components").getAsJsonObject("minecraft:potion_contents").get("potion").getAsString())
				.distinct()
				.forEach(potion -> {
					String arrow = recipe.get("material").getAsString();
					String filling = Keys.potion(source, potion);
					Method method = new Method(Kind.CRAFT, Keys.potion(result.get("id").getAsString(), potion), result.get("count").getAsDouble(),
							Map.of(arrow, 8.0, filling, 1.0), SECONDS_PER_CRAFT, "Craft", 0);
					add(method);
					addGrid(method, List.of(arrow, arrow, arrow, arrow, filling, arrow, arrow, arrow, arrow));
				});
	}

	// Trades

	private void addTrade(String path, JsonObject trade) {
		String[] parts = path.split("/");
		if (parts.length != 3 || !parts[1].matches("[1-5]") || trade.has("additional_wants")) return;
		JsonObject wants = trade.getAsJsonObject("wants");
		JsonObject gives = trade.getAsJsonObject("gives");
		int price = wants.has("count") ? wants.get("count").getAsInt() : 1;
		double count = gives.has("count") ? gives.get("count").getAsDouble() : 1;
		int perRestock = trade.has("max_uses") ? trade.get("max_uses").getAsInt() : 4;
		// Curing fletchers barely moves the stick price, so assume nobody bothers.
		int discount = parts[0].equals("fletcher") ? 0 : discount(trade);
		String villager = parts[0].equals("smith") ? "an armorer, toolsmith or weaponsmith" : article(LEVELS.get(Integer.parseInt(parts[1]) - 1) + " " + parts[0]);
		String item = wants.get("id").getAsString();
		String output = gives.get("id").getAsString();

		if (output.equals(Keys.EMERALD)) {
			Method sell = new Method(Kind.SELL, output, count, Map.of(item, (double) Math.max(1, price - discount)), SECONDS_PER_SELL, "Sell to " + villager, perRestock);
			add(sell);
			// Sticks need no farm and no cured villagers, so they are what most trading halls run on.
			if (item.equals("minecraft:stick")) usual.put(output, sell.id());
		} else if (item.equals(Keys.EMERALD)) {
			double cost = Math.max(1, price - discount);
			if (trade.has("given_item_modifier")) {
				JsonObject levels = enchantLevels(trade.get("given_item_modifier"));
				if (levels == null) return;
				// Enchanted gear costs one more emerald per enchanting level.
				cost = IntStream.rangeClosed(levels.get("min").getAsInt(), levels.get("max").getAsInt())
						.map(level -> Math.clamp(price + level - discount, 1, MAX_PRICE)).average().orElseThrow();
			}
			add(new Method(Kind.BUY, output, count, Map.of(Keys.EMERALD, cost), SECONDS_PER_BUY, "Buy from " + villager, perRestock));
		}
	}

	/** The best price for each thing. Whoever trades it dearer is only worth a visit when that one is sold out. */
	private void addDeals(Collection<Deal> deals) {
		Map<String, Deal> buys = new TreeMap<>();
		Map<String, Deal> sells = new TreeMap<>();
		for (Deal deal : deals) {
			if (deal.output().equals(Keys.EMERALD)) {
				if (deal.inputs().size() == 1 && emeraldSeconds == 0) sells.merge(deal.inputs().keySet().iterator().next(), deal, (a, b) -> total(a) / a.count() <= total(b) / b.count() ? a : b);
			} else if (deal.emeralds() > 0) {
				buys.merge(deal.output(), deal, (a, b) -> a.emeralds() / a.count() <= b.emeralds() / b.count() ? a : b);
			}
		}
		if (emeraldSeconds > 0) {
			Method own = Method.gather(Keys.EMERALD, emeraldSeconds, "Trade for more emeralds");
			add(own);
			usual.put(Keys.EMERALD, own.id());
		}
		sells.forEach((item, deal) -> {
			Method sell = new Method(Kind.SELL, Keys.EMERALD, deal.count(), deal.inputs(), SECONDS_PER_SELL, "Sell to " + article(deal.villager()), deal.perRestock());
			add(sell);
			if (item.equals("minecraft:stick")) usual.put(Keys.EMERALD, sell.id());
		});
		buys.values().forEach(deal -> add(new Method(Kind.BUY, deal.output(), deal.count(), deal.inputs(), SECONDS_PER_BUY, "Buy from " + article(deal.villager()), deal.perRestock())));
	}

	private static double total(Deal deal) {
		return deal.inputs().values().stream().mapToDouble(count -> count).sum();
	}

	/** Two books of the same level make one of the next, for levels that nobody sells or only at a bad price. */
	private void addCombines() {
		data.enchantments.forEach((name, enchantment) -> {
			String id = "minecraft:" + name;
			int highest = enchantment.get("max_level").getAsInt();
			// How often the book one level lower may have been combined already, or -1 when there is no way to get it.
			int combined = isSold(Keys.book(id, 1)) ? 0 : -1;
			for (int level = 2; level <= highest; level++) {
				boolean sold = isSold(Keys.book(id, level));
				// A level that is sold is only worth combining when no level above depends on it.
				int most = !sold ? MOST_COMBINES : IntStream.rangeClosed(level, highest).allMatch(above -> isSold(Keys.book(id, above))) ? 1 : 0;
				boolean possible = combined >= 0 && combined < most;
				if (possible) {
					int cost = Math.max(1, enchantment.get("anvil_cost").getAsInt() / 2) * level;
					add(new Method(Kind.COMBINE, Keys.book(id, level), 1, Map.of(Keys.book(id, level - 1), 2.0, Keys.XP, (double) Anvil.xpForLevel(cost)), SECONDS_PER_COMBINE, "Combine two in an anvil", 0));
				}
				combined = possible ? combined + 1 : sold ? 0 : -1;
			}
		});
	}

	private boolean isSold(String key) {
		return of(key).stream().anyMatch(method -> method.kind() == Kind.BUY);
	}

	private static JsonObject enchantLevels(JsonElement modifiers) {
		if (!modifiers.isJsonArray()) return null;
		for (JsonElement modifier : modifiers.getAsJsonArray()) {
			if (modifier.getAsJsonObject().get("type").getAsString().equals("minecraft:enchant_with_levels")) {
				return modifier.getAsJsonObject().getAsJsonObject("levels");
			}
		}
		return null;
	}

	private int discount(JsonObject trade) {
		return trade.has("reputation_discount") ? (int) Math.floor(trade.get("reputation_discount").getAsDouble() * reputation) : 0;
	}

	private static String article(String noun) {
		return ("aeiou".indexOf(noun.charAt(0)) >= 0 ? "an " : "a ") + noun;
	}

	private void addBooks() {
		JsonObject trade = data.trades.get("librarian/1/emerald_and_book_enchanted_book");
		if (trade == null) return;
		Set<String> doublePrice = data.enchantmentsIn("#minecraft:double_trade_price");
		Set<String> curses = data.enchantmentsIn("#minecraft:curse");
		for (String enchantment : data.enchantmentsIn("#minecraft:tradeable")) {
			if (curses.contains(enchantment)) continue;
			int maxLevel = data.enchantments.get(enchantment.substring("minecraft:".length())).get("max_level").getAsInt();
			for (int level = 1; level <= maxLevel; level++) {
				double price = bookPrice(level, doublePrice.contains(enchantment), discount(trade));
				add(new Method(Kind.BUY, Keys.book(enchantment, level), 1, Map.of(Keys.EMERALD, price, "minecraft:book", 1.0), SECONDS_PER_BUY,
						"Buy from a librarian", trade.get("max_uses").getAsInt()));
			}
		}
	}

	/** The recipe files only list the shortest flight. */
	private void addRockets() {
		for (int flight = 2; flight <= 3; flight++) {
			Method method = new Method(Kind.CRAFT, "minecraft:firework_rocket{" + flight + "}", 3, Map.of("minecraft:paper", 1.0, "minecraft:gunpowder", (double) flight),
					SECONDS_PER_CRAFT, "Craft", 0);
			add(method);
			List<String> cells = new ArrayList<>(Collections.nCopies(flight, "minecraft:gunpowder"));
			cells.add("minecraft:paper");
			addGrid(method, cells);
		}
	}

	/** Average over the cheaper half of prices, because players reroll a librarian until it is decent. */
	private static double bookPrice(int level, boolean doubled, int discount) {
		int spread = 5 + level * 10;
		return IntStream.range(0, spread / 2)
				.map(roll -> Math.min(MAX_PRICE, (2 + roll + 3 * level) * (doubled ? 2 : 1)))
				.map(price -> Math.max(1, price - discount)).average().orElseThrow();
	}

	// Gathering

	private void addSources() {
		try (InputStream file = Methods.class.getResourceAsStream("/kittracker/sources.json")) {
			JsonObject json = JsonParser.parseReader(new InputStreamReader(file, StandardCharsets.UTF_8)).getAsJsonObject();
			for (JsonElement element : json.getAsJsonArray("sources")) {
				JsonObject source = element.getAsJsonObject();
				Map<String, Double> inputs = new LinkedHashMap<>();
				if (source.has("inputs")) source.getAsJsonObject("inputs").entrySet().forEach(input -> inputs.put(input.getKey(), input.getValue().getAsDouble()));
				double count = source.has("count") ? source.get("count").getAsDouble() : 1;
				for (String item : data.members(source.get("item").getAsString())) {
					Method method = new Method(Kind.GATHER, item, count, inputs, source.get("seconds").getAsDouble(), source.get("how").getAsString(), 0);
					add(method);
					if (source.has("farm")) onlyIfChosen.add(method);
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
