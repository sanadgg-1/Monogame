package sanadianhud.element;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Style;

/** How many of the items that matter in a fight you carry, over the whole inventory. */
public final class Supplies extends Element {
	private static final float ROW = 17;
	private static final int PER_COLUMN = 6;

	private record Count(ItemStack icon, int count) {}

	private final Option.Items watched = items("items", "Items", "Hold an item and press \"Add the held item\". Click one to remove it",
			"minecraft:totem_of_undying", "minecraft:enchanted_golden_apple", "minecraft:golden_apple", "minecraft:ender_pearl", "minecraft:experience_bottle", "minecraft:end_crystal", "minecraft:wind_charge",
			"minecraft:firework_rocket", "minecraft:arrow", "minecraft:spectral_arrow", "minecraft:tipped_arrow", "minecraft:cobweb", "minecraft:cooked_beef", "minecraft:golden_carrot");
	private final Option.Toggle empty = toggle("empty", "Show what ran out", "Keeps an item in the list, in red, after you used the last one", true);
	private final List<Count> counts = new ArrayList<>();
	private final Map<Item, Boolean> carriedBefore = new HashMap<>();
	private float columnWidth;

	public Supplies() {
		super("supplies", "Supplies", "Totems, golden apples, pearls, arrows and anything else you add, counted over your whole inventory", Home.BOTTOM_RIGHT, 0.75F, true);
	}

	/** Forgets what ran out, for a new world. */
	public void clear() {
		carriedBefore.clear();
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		counts.clear();
		Inventory inventory = client.player.getInventory();
		for (String id : watched.ids()) {
			Identifier key = Identifier.tryParse(id);
			Item item = key == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(key);
			if (item == Items.AIR) continue;
			int count = inventory.countItem(item);
			if (count > 0) carriedBefore.put(item, true);
			if (count > 0 || empty.on() && carriedBefore.containsKey(item)) counts.add(new Count(new ItemStack(item), count));
		}
		if (counts.isEmpty() && preview) counts.addAll(List.of(new Count(new ItemStack(Items.TOTEM_OF_UNDYING), 3), new Count(new ItemStack(Items.GOLDEN_APPLE), 32), new Count(new ItemStack(Items.ENDER_PEARL), 16)));
		float text = 0;
		for (Count count : counts) text = Math.max(text, canvas.width(Canvas.Type.MEDIUM, String.valueOf(count.count)));
		columnWidth = 16 + 4 + text + 5;
		int columns = Math.ceilDiv(counts.size(), PER_COLUMN);
		width = 3 + columns * columnWidth;
		height = Math.min(counts.size(), PER_COLUMN) * ROW + 3;
		return !counts.isEmpty();
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.panel(0, 0, width, height);
		for (int i = 0; i < counts.size(); i++) {
			Count count = counts.get(i);
			float x = 3 + i / PER_COLUMN * columnWidth;
			float y = 2 + i % PER_COLUMN * ROW;
			canvas.item(count.icon, x, y);
			if (count.count == 0) canvas.fill(x, y, 16, 16, Colors.fade(0xFF0D0F15, 0.55F));
			canvas.text(Canvas.Type.MEDIUM, String.valueOf(count.count), x + 20, y + 8, count.count == 0 ? Style.BAD : Style.TEXT);
		}
	}
}
