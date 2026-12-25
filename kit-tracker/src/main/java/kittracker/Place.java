package kittracker;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import kittracker.plan.Stock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** A container the player has opened, with what was in it the last time. */
public final class Place {
	/** Where the ender chest is saved. It is the same everywhere. */
	static final String ENDER_CHEST = "ender_chest";

	/** The dimension, or {@link #ENDER_CHEST}. */
	public final String dimension;
	public final BlockPos pos;
	/** Slots, which tells a single chest from a double one. */
	public final int size;
	public final Item block;
	public String name = "";
	/** Whether its contents count towards kits. */
	public boolean counted = true;
	/** When it was last opened, in milliseconds since 1970. */
	public long seen;
	private List<ItemStack> items = List.of();
	private Stock stock = new Stock();
	private Stock loose = new Stock();
	private List<Things.Box> boxes = List.of();

	/** The chunk is loaded, but the container is not there. */
	public transient boolean notFound;

	Place(String dimension, BlockPos pos, int size, Item block) {
		this.dimension = dimension;
		this.pos = pos;
		this.size = size;
		this.block = block;
	}

	public List<ItemStack> items() {
		return items;
	}

	/** Everything inside, including what is in shulker boxes. */
	public Stock stock() {
		return stock;
	}

	/** Only what lies in it itself, without what is in shulker boxes. */
	Stock loose() {
		return loose;
	}

	List<Things.Box> boxes() {
		return boxes;
	}

	void setItems(List<ItemStack> items) {
		this.items = items;
		stock = new Stock();
		Things.count(items.stream(), stock);
		loose = new Stock();
		Things.count(items.stream().filter(stack -> Things.inside(stack).findAny().isEmpty()), loose);
		boxes = Things.boxes(items.stream());
	}

	public boolean isEnderChest() {
		return dimension.equals(ENDER_CHEST);
	}

	public String displayName() {
		return name.isBlank() ? new ItemStack(block).getHoverName().getString() : name;
	}

	/** Unique per place, and safe as a file name. */
	String id() {
		return isEnderChest() ? ENDER_CHEST : dimension.replaceAll("[^a-z0-9_.-]", "_") + "_" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ();
	}

	JsonObject save(HolderLookup.Provider registries) {
		JsonObject json = new JsonObject();
		json.addProperty("dimension", dimension);
		json.addProperty("x", pos.getX());
		json.addProperty("y", pos.getY());
		json.addProperty("z", pos.getZ());
		json.addProperty("size", size);
		json.addProperty("block", BuiltInRegistries.ITEM.getKey(block).toString());
		json.addProperty("name", name);
		json.addProperty("counted", counted);
		json.addProperty("seen", seen);
		json.add("items", SaveFiles.encodeAll(items, registries));
		return json;
	}

	static Place load(JsonObject json, HolderLookup.Provider registries) {
		Place place = new Place(json.get("dimension").getAsString(),
				new BlockPos(json.get("x").getAsInt(), json.get("y").getAsInt(), json.get("z").getAsInt()),
				json.get("size").getAsInt(), BuiltInRegistries.ITEM.getValue(Identifier.parse(json.get("block").getAsString())));
		place.name = json.get("name").getAsString();
		place.counted = json.get("counted").getAsBoolean();
		place.seen = json.get("seen").getAsLong();
		List<ItemStack> items = new ArrayList<>();
		for (JsonElement item : json.getAsJsonArray("items")) {
			ItemStack stack = SaveFiles.decode(item, registries);
			if (!stack.isEmpty()) items.add(stack);
		}
		place.setItems(items);
		return place;
	}
}
