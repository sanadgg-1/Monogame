package sanadianhud.element;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Smooth;
import sanadianhud.Style;

/** A short list of what you just picked up, with how many you have now. */
public final class Pickups extends Element {
	private static final float ROW = 17;
	private static final int FADE_MILLIS = 350;
	private static final int MAX_ROWS = 6;

	private static final class Entry {
		private final ItemStack icon;
		private final Smooth slide = new Smooth(14);
		private int gained;
		private int total;
		private long last;

		private Entry(ItemStack icon) {
			this.icon = icon;
			slide.jump(1);
		}
	}

	private final Option.Slider seconds = slider("seconds", "Shown for", "How long an item stays in the list", 1, 15, 4, " s");
	private final Option.Toggle total = toggle("total", "Total", "How many you carry now", true);
	private final List<Entry> entries = new ArrayList<>();
	private Map<ItemKey, Integer> before;

	/** Items count as the same when they have the same name. */
	private record ItemKey(net.minecraft.world.item.Item item, String name) {}

	public Pickups() {
		super("pickups", "Pickup feed", "Shows what you just picked up and how many you have now", Home.LEFT, 0.75F, true);
	}

	public void clear() {
		before = null;
		entries.clear();
	}

	/** Call once per tick. */
	public void tick() {
		// Moving items in and out of a chest is not picking up.
		if (client.gui.screen() != null || client.player == null) {
			before = null;
			return;
		}
		Map<ItemKey, Integer> now = new HashMap<>();
		Map<ItemKey, ItemStack> icons = new HashMap<>();
		Inventory inventory = client.player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.isEmpty()) continue;
			ItemKey key = new ItemKey(stack.getItem(), stack.getHoverName().getString());
			now.merge(key, stack.getCount(), Integer::sum);
			icons.putIfAbsent(key, stack);
		}
		if (before != null && on) now.forEach((key, count) -> {
			int gained = count - before.getOrDefault(key, 0);
			if (gained > 0) add(icons.get(key), gained, count);
		});
		for (Entry entry : entries) entry.total = now.getOrDefault(new ItemKey(entry.icon.getItem(), entry.icon.getHoverName().getString()), 0);
		before = now;
	}

	private void add(ItemStack stack, int gained, int count) {
		Entry entry = entries.stream().filter(there -> ItemStack.isSameItem(there.icon, stack) && there.icon.getHoverName().equals(stack.getHoverName())).findFirst().orElse(null);
		if (entry == null) {
			entry = new Entry(stack.copyWithCount(1));
			entries.addFirst(entry);
			if (entries.size() > MAX_ROWS) entries.removeLast();
		}
		entry.gained += gained;
		entry.total = count;
		entry.last = Util.getMillis();
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		long now = Util.getMillis();
		for (Iterator<Entry> all = entries.iterator(); all.hasNext(); ) if (now - all.next().last > seconds.value() * 1000L) all.remove();
		if (entries.isEmpty() && preview) {
			Entry example = new Entry(new ItemStack(Items.DIAMOND));
			example.gained = 3;
			example.total = 27;
			example.last = now;
			example.slide.jump(0);
			entries.add(example);
		}
		width = 0;
		for (Entry entry : entries) width = Math.max(width, rowWidth(canvas, entry));
		height = entries.size() * (ROW + 2) - 2;
		return !entries.isEmpty();
	}

	private float rowWidth(Canvas canvas, Entry entry) {
		return 24 + canvas.width(Canvas.Type.BOLD, "+" + entry.gained) + 4 + canvas.width(Canvas.Type.MEDIUM, entry.icon.getHoverName()) + (total.on() ? 6 + canvas.width(Canvas.Type.SMALL, String.valueOf(entry.total)) : 0) + 6;
	}

	@Override
	protected void draw(Canvas canvas) {
		long now = Util.getMillis();
		float y = 0;
		for (Entry entry : entries) {
			float in = entry.slide.to(0);
			float left = (seconds.value() * 1000F - (now - entry.last)) / FADE_MILLIS;
			canvas.alpha = Math.clamp(Math.min(1 - in, left), 0F, 1F);
			canvas.push(-14 * in, y, 1);
			float rowWidth = rowWidth(canvas, entry);
			canvas.panel(0, 0, rowWidth, ROW);
			if (canvas.alpha > 0.5F) canvas.item(entry.icon, 4, 0.5F);
			float x = 24;
			x += canvas.text(Canvas.Type.BOLD, "+" + entry.gained, x, ROW / 2, canvas.style.accentText(0.4F)) + 4;
			x += canvas.text(Canvas.Type.MEDIUM, Component.empty().append(entry.icon.getHoverName()).withStyle(entry.icon.getRarity().color()), x, ROW / 2, Style.TEXT) + 6;
			if (total.on()) canvas.text(Canvas.Type.SMALL, String.valueOf(entry.total), x, ROW / 2, Colors.fade(Style.FAINT, 1));
			canvas.pop();
			canvas.alpha = 1;
			y += ROW + 2;
		}
	}
}
