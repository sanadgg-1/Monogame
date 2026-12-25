package kittracker;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import kittracker.plan.Deal;
import kittracker.plan.Price;
import kittracker.plan.Restock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** A villager the player has traded with, and what it offered the last time. */
public final class Trader {
	private static final List<String> LEVELS = List.of("Novice", "Apprentice", "Journeyman", "Expert", "Master");

	/** Whether villagers here restock at once and as often as they like, as on servers with a plugin for that. */
	static boolean endless;

	public final UUID id;
	public final String dimension;
	public final String profession;
	public final int level;
	public final List<Offer> offers;
	/** When its trades were last open, in milliseconds since 1970. */
	public final long seen;
	final Restock restock;
	public BlockPos pos;

	Trader(UUID id, String dimension, BlockPos pos, String profession, int level, List<Offer> offers, long seen, Restock restock) {
		this.id = id;
		this.dimension = dimension;
		this.pos = pos;
		this.profession = profession;
		this.level = level;
		this.offers = offers;
		this.seen = seen;
		this.restock = restock;
	}

	/** Someone the player has not traded with yet, with the trades that they probably have. */
	public static Trader likely(UUID id, String dimension, BlockPos pos, String profession, int level, List<Offer> offers) {
		return new Trader(id, dimension, pos, profession, level, offers, 0, new Restock(0, 0, 0, 0));
	}

	/** Such as "Master Librarian". */
	public String displayName() {
		String name = BuiltInRegistries.VILLAGER_PROFESSION.getValue(Identifier.parse(profession)).name().getString();
		return LEVELS.get(Math.clamp(level, 1, 5) - 1) + " " + name;
	}

	/** What it trades for emeralds, for the planner. */
	Stream<Deal> deals() {
		return offers.stream().map(offer -> offer.deal(profession.substring(profession.indexOf(':') + 1).replace('_', ' '))).filter(Objects::nonNull);
	}

	/** Whether a trade was used up and has probably not restocked yet. */
	public boolean soldOut(Offer offer) {
		return offer.soldOut() && restocksIn() > 0;
	}

	/** Ticks until used up trades have probably restocked, or 0. */
	public int restocksIn() {
		return endless ? 0 : restock.ticksLeft(GameTime.now());
	}

	JsonObject save(HolderLookup.Provider registries) {
		JsonObject json = new JsonObject();
		json.addProperty("id", id.toString());
		json.addProperty("dimension", dimension);
		json.addProperty("x", pos.getX());
		json.addProperty("y", pos.getY());
		json.addProperty("z", pos.getZ());
		json.addProperty("profession", profession);
		json.addProperty("level", level);
		json.addProperty("seen", seen);
		json.addProperty("soldOutAt", restock.soldOutAt());
		json.addProperty("day", restock.day());
		json.addProperty("dayTick", restock.dayTick());
		json.addProperty("restocks", restock.times());
		JsonArray saved = new JsonArray();
		for (Offer offer : offers) {
			JsonElement cost = SaveFiles.encode(offer.cost(), registries);
			JsonElement gives = SaveFiles.encode(offer.gives(), registries);
			if (cost == null || gives == null) continue;
			JsonObject trade = new JsonObject();
			trade.add("cost", cost);
			if (!offer.extra().isEmpty()) trade.add("extra", SaveFiles.encode(offer.extra(), registries));
			trade.add("gives", gives);
			trade.addProperty("uses", offer.uses());
			trade.addProperty("maxUses", offer.maxUses());
			Price price = offer.price();
			if (price.multiplier() > 0) {
				trade.addProperty("base", price.base());
				trade.addProperty("demand", price.demand());
				trade.addProperty("multiplier", price.multiplier());
				trade.addProperty("special", price.special());
			}
			saved.add(trade);
		}
		json.add("offers", saved);
		return json;
	}

	static Trader load(JsonObject json, HolderLookup.Provider registries) {
		List<Offer> offers = new ArrayList<>();
		for (JsonElement element : json.getAsJsonArray("offers")) {
			JsonObject trade = element.getAsJsonObject();
			ItemStack cost = SaveFiles.decode(trade.get("cost"), registries);
			ItemStack gives = SaveFiles.decode(trade.get("gives"), registries);
			ItemStack extra = trade.has("extra") ? SaveFiles.decode(trade.get("extra"), registries) : ItemStack.EMPTY;
			Price price = trade.has("base") ? new Price(trade.get("base").getAsInt(), trade.get("demand").getAsInt(), trade.get("multiplier").getAsFloat(), trade.get("special").getAsInt(), cost.getMaxStackSize()) : null;
			if (!cost.isEmpty() && !gives.isEmpty()) offers.add(new Offer(cost, extra, gives, trade.get("uses").getAsInt(), trade.get("maxUses").getAsInt(), price));
		}
		Restock restock = json.has("soldOutAt") ? new Restock(json.get("soldOutAt").getAsLong(), json.get("day").getAsLong(), json.get("dayTick").getAsInt(), json.get("restocks").getAsInt()) : new Restock(0, 0, 0, 0);
		return new Trader(UUID.fromString(json.get("id").getAsString()), json.get("dimension").getAsString(),
				new BlockPos(json.get("x").getAsInt(), json.get("y").getAsInt(), json.get("z").getAsInt()),
				json.get("profession").getAsString(), json.get("level").getAsInt(), offers, json.get("seen").getAsLong(), restock);
	}
}
