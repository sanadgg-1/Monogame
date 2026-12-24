package kittracker;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import kittracker.plan.Thing;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A named list of items, and how many sets of it are wanted. */
public final class Kit {
	/** One item of a kit. The stack always has a count of one. */
	public static final class Line {
		public ItemStack stack;
		public int count;

		Line(ItemStack stack, int count) {
			this.stack = stack.copyWithCount(1);
			this.count = count;
		}

		public Thing thing() {
			return Things.wanted(stack);
		}
	}

	public String name;
	public int wanted = 1;
	public final List<Line> lines = new ArrayList<>();

	public Kit(String name) {
		this.name = name;
	}

	/** Adds or, with a negative count, removes. */
	public void add(ItemStack stack, int count) {
		Thing thing = Things.wanted(stack);
		for (Line line : lines) {
			if (line.thing().equals(thing)) {
				line.count += count;
				lines.removeIf(any -> any.count <= 0);
				return;
			}
		}
		if (count > 0) lines.add(new Line(stack, count));
	}

	/** Adds loose items as they are, and shulker boxes as their contents plus an empty box. */
	public void addAll(Stream<ItemStack> stacks) {
		stacks.filter(stack -> !stack.isEmpty()).forEach(stack -> {
			List<ItemStack> inside = Things.inside(stack).toList();
			if (inside.isEmpty()) {
				add(stack, stack.getCount());
			} else {
				addAll(inside.stream());
				add(new ItemStack(stack.getItem()), stack.getCount());
			}
		});
	}

	public int count(ItemStack stack) {
		Thing thing = Things.wanted(stack);
		return lines.stream().filter(line -> line.thing().equals(thing)).mapToInt(line -> line.count).sum();
	}

	public Map<Thing, Integer> contents() {
		Map<Thing, Integer> contents = new LinkedHashMap<>();
		for (Line line : lines) contents.merge(line.thing(), line.count, Integer::sum);
		return contents;
	}

	JsonObject save(HolderLookup.Provider registries) {
		JsonObject json = new JsonObject();
		json.addProperty("name", name);
		json.addProperty("wanted", wanted);
		JsonArray items = new JsonArray();
		for (Line line : lines) {
			JsonElement item = SaveFiles.encode(line.stack, registries);
			if (item == null) continue;
			JsonObject entry = new JsonObject();
			entry.addProperty("count", line.count);
			entry.add("item", item);
			items.add(entry);
		}
		json.add("items", items);
		return json;
	}

	static Kit load(JsonObject json, HolderLookup.Provider registries) {
		Kit kit = new Kit(json.get("name").getAsString());
		kit.wanted = json.get("wanted").getAsInt();
		for (JsonElement element : json.getAsJsonArray("items")) {
			ItemStack stack = SaveFiles.decode(element.getAsJsonObject().get("item"), registries);
			if (!stack.isEmpty() && !stack.is(Items.AIR)) kit.lines.add(new Line(stack, element.getAsJsonObject().get("count").getAsInt()));
		}
		return kit;
	}
}
