package kitautopilot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import kittracker.KitTracker;
import kittracker.Offer;
import kittracker.Things;
import kittracker.Tracker;
import kittracker.plan.Gear;
import kittracker.plan.GearPlanner.Job;
import kittracker.plan.Keys;
import kittracker.plan.Planner.Step;
import kittracker.plan.Thing;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Buttons beside chests and shulker boxes that move exactly one kit, or whatever the plan needs next. */
final class Packer {
	private static final String NAME = "Kit Packer";
	private static final int BUTTON_WIDTH = 78;
	/** Slots left free when taking supplies, so there is room to work with them. */
	private static final int KEEP_FREE = 5;
	private static final int MAX_CHECKS = 3;
	private static final int MAX_LISTED = 3;

	private enum Mode {
		PACK("Pack kit", "Puts one whole kit in here, counting what is in it already"),
		TAKE("Take kit", "Takes one whole kit, counting what you carry already"),
		SUPPLIES("Take supplies", "Takes what your plan still uses: emeralds, books, gear for the anvil, brewing ingredients");

		final String label;
		final String help;

		Mode(String label, String help) {
			this.label = label;
			this.help = help;
		}
	}

	private final Config config;
	private final Clicks clicks;

	private List<Button> buttons = List.of();
	private AbstractContainerMenu buttonsFor;
	private Mode mode;
	private AbstractContainerMenu menu;
	private int moved;
	private int checks;
	private boolean full;
	/** What is still wanted of each supply. */
	private final Map<String, Double> supplies = new HashMap<>();
	private final Map<Gear, Integer> gearToTake = new HashMap<>();

	Packer(Config config, Clicks clicks) {
		this.config = config;
		this.clicks = clicks;
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> addButtons(screen));
	}

	void stop() {
		mode = null;
	}

	private void addButtons(Screen screen) {
		if (!config.packer || !(screen instanceof AbstractContainerScreen<?> container) || !(container.getMenu() instanceof ChestMenu || container.getMenu() instanceof ShulkerBoxMenu)) return;
		buttonsFor = container.getMenu();
		buttons = new ArrayList<>();
		int x = container.leftPos + container.imageWidth + 3;
		int y = container.topPos + 16;
		for (Mode each : Mode.values()) {
			Button button = Button.builder(Component.literal(each.label), pressed -> start(each)).bounds(x, y, Math.min(BUTTON_WIDTH, screen.width - x - 2), 16)
					.tooltip(Tooltip.create(Component.literal(each.help))).build();
			button.visible = false;
			buttons.add(button);
			Screens.getWidgets(screen).add(button);
			y += 18;
		}
		ScreenKeyboardEvents.allowKeyPress(screen).register((pressedIn, event) -> {
			if (!KitAutopilot.packKey.matches(event) || !available()) return true;
			start(Mode.PACK);
			return false;
		});
	}

	/** Servers build their shops out of chests too, and clicking around in those could sell things. */
	private boolean available() {
		return KitAutopilot.isOn() && KitTracker.isContainer(buttonsFor) && !KitAutopilot.tracker().kit().lines.isEmpty();
	}

	private void start(Mode mode) {
		this.mode = mode;
		menu = Minecraft.getInstance().player.containerMenu;
		moved = 0;
		checks = 0;
		full = false;
		if (mode == Mode.SUPPLIES) listSupplies();
	}

	void tick(LocalPlayer player) {
		if (player.containerMenu == buttonsFor) buttons.forEach(button -> button.visible = available());
		if (mode == null) return;
		if (player.containerMenu != menu) {
			mode = null;
			return;
		}
		while (clicks.ready()) {
			if (mode == Mode.SUPPLIES ? !takeSupply() : !moveKitItem()) {
				if (checks++ < MAX_CHECKS && moved > 0 && !full) {
					// Asks the server whether everything arrived, and goes on if not.
					moved = 0;
					clicks.sync();
					return;
				}
				finish();
				return;
			}
			moved++;
		}
	}

	// One kit

	private boolean packing() {
		return mode == Mode.PACK;
	}

	private List<Slot> from() {
		return packing() ? carriedToPack() : Slots.container(menu);
	}

	private List<Slot> to() {
		return packing() ? Slots.container(menu) : Slots.carried(menu);
	}

	/** Backpack before hotbar. Used and named gear stays with the player. */
	private List<Slot> carriedToPack() {
		return Slots.carried(menu).stream().filter(slot -> !slot.getItem().isDamaged() && !slot.getItem().has(DataComponents.CUSTOM_NAME))
				.sorted((a, b) -> Boolean.compare(Inventory.isHotbarSlot(a.getContainerSlot()), Inventory.isHotbarSlot(b.getContainerSlot()))).toList();
	}

	/** What one kit holds, without the box it goes in. */
	private Map<Thing, Integer> kit() {
		Map<Thing, Integer> kit = new HashMap<>(KitAutopilot.tracker().kit().contents());
		if (packing() && menu instanceof ShulkerBoxMenu) kit.remove(new Thing.Plain(Keys.SHULKER_BOX));
		return kit;
	}

	/** Moves one stack of whatever is still missing. */
	private boolean moveKitItem() {
		Map<Thing, Integer> missing = missing();
		for (Map.Entry<Thing, Integer> entry : missing.entrySet()) {
			Slot source = from().stream().filter(slot -> slot.hasItem() && matches(entry.getKey(), slot.getItem()))
					.min((a, b) -> Integer.compare(extras(entry.getKey(), a.getItem()), extras(entry.getKey(), b.getItem()))).orElse(null);
			if (source == null) continue;
			int before = source.getItem().getCount();
			if (before <= entry.getValue()) {
				clicks.move(source);
			} else {
				Slot room = roomForAll(source.getItem(), entry.getValue());
				if (room == null) {
					full = true;
					return false;
				}
				clicks.movePart(source, room, entry.getValue());
			}
			if (source.getItem().getCount() == before) {
				full = true;
				return false;
			}
			return true;
		}
		return false;
	}

	private Slot roomForAll(ItemStack stack, int count) {
		Slot same = to().stream().filter(slot -> ItemStack.isSameItemSameComponents(slot.getItem(), stack) && slot.getItem().getCount() + count <= stack.getMaxStackSize()).findFirst().orElse(null);
		return same != null ? same : Slots.empty(to());
	}

	/** How much of each thing the target still lacks for one kit. */
	private Map<Thing, Integer> missing() {
		Map<Thing, Integer> missing = new HashMap<>();
		Set<Slot> used = new HashSet<>();
		List<Slot> there = to();
		// Fussiest gear first, so a plain sword does not claim the one with every enchantment.
		List<Map.Entry<Thing, Integer>> wants = kit().entrySet().stream().sorted((a, b) -> Integer.compare(fussiness(b.getKey()), fussiness(a.getKey()))).toList();
		for (Map.Entry<Thing, Integer> want : wants) {
			int left = want.getValue();
			for (Slot slot : there) {
				if (left <= 0) break;
				if (!slot.hasItem() || !matches(want.getKey(), slot.getItem()) || !used.add(slot)) continue;
				left -= slot.getItem().getCount();
			}
			if (left > 0) missing.put(want.getKey(), left);
		}
		return missing;
	}

	private static int fussiness(Thing thing) {
		return thing instanceof Gear gear ? gear.enchants().values().stream().mapToInt(level -> level).sum() : 0;
	}

	/** How much better than needed a piece of gear is. */
	private static int extras(Thing want, ItemStack stack) {
		return want instanceof Gear ? fussiness(Things.of(stack)) - fussiness(want) : 0;
	}

	private static boolean matches(Thing want, ItemStack stack) {
		return switch (want) {
			case Gear gear -> Things.of(stack) instanceof Gear piece && piece.covers(gear);
			case Thing.Plain(String key) -> Things.inside(stack).findAny().isEmpty() && isOneOf(key, stack);
		};
	}

	private static boolean isOneOf(String key, ItemStack stack) {
		return Keys.isChoice(key) ? KitAutopilot.tracker().methods().members(key).contains(Offer.key(stack)) : Offer.key(stack).equals(key);
	}

	private void finish() {
		if (mode == Mode.SUPPLIES) {
			KitAutopilot.say(NAME, full ? "took what fits, your inventory is full" : "took everything in here that your plan uses");
		} else {
			Map<Thing, Integer> missing = missing();
			String list = missing.entrySet().stream().limit(MAX_LISTED).map(entry -> entry.getValue() + " " + name(entry.getKey())).collect(Collectors.joining(", "))
					+ (missing.size() > MAX_LISTED ? " and " + (missing.size() - MAX_LISTED) + " more" : "");
			if (missing.isEmpty()) KitAutopilot.say(NAME, packing() ? "one whole kit is in here" : "you have one whole kit");
			else KitAutopilot.say(NAME, (full ? "no room for " : "still missing ") + list);
		}
		mode = null;
	}

	private static String name(Thing thing) {
		return switch (thing) {
			case Gear gear -> KitAutopilot.name(gear.isBook() ? Keys.book(gear.enchants()) : gear.item());
			case Thing.Plain(String key) -> KitAutopilot.name(key);
		};
	}

	// Supplies

	private void listSupplies() {
		Tracker tracker = KitAutopilot.tracker();
		tracker.refresh();
		supplies.clear();
		gearToTake.clear();
		for (Step step : tracker.plan().steps()) step.method().inputs().forEach((key, count) -> supplies.merge(key, count * step.times(), Double::sum));
		for (Job job : tracker.plan().jobs()) {
			job.needs().forEach((key, count) -> supplies.merge(key, count * job.count(), Double::sum));
			if (job.owned()) gearToTake.merge(job.start(), job.count(), Integer::sum);
		}
		supplies.remove(Keys.XP);
		for (Slot slot : Slots.carried(menu)) if (slot.hasItem()) took(slot.getItem(), slot.getItem().getCount());
	}

	private boolean takeSupply() {
		List<Slot> carried = Slots.carried(menu);
		if (carried.stream().filter(slot -> !slot.hasItem()).count() <= KEEP_FREE) {
			full = true;
			return false;
		}
		Slot source = Slots.find(Slots.container(menu), stack -> supplyFor(stack) != null || gearToTake.getOrDefault(Things.of(stack), 0) > 0);
		if (source == null) return false;
		ItemStack stack = source.getItem().copy();
		clicks.move(source);
		int count = stack.getCount() - source.getItem().getCount();
		if (count == 0) {
			full = true;
			return false;
		}
		took(stack, count);
		return true;
	}

	private String supplyFor(ItemStack stack) {
		if (!Things.inside(stack).findAny().isEmpty()) return null;
		return supplies.entrySet().stream().filter(entry -> entry.getValue() > 0 && isOneOf(entry.getKey(), stack)).map(Map.Entry::getKey).findFirst().orElse(null);
	}

	private void took(ItemStack stack, int count) {
		if (Things.of(stack) instanceof Gear gear && gearToTake.containsKey(gear)) {
			gearToTake.merge(gear, -count, Integer::sum);
			return;
		}
		String key = supplyFor(stack);
		if (key != null) supplies.merge(key, (double) -count, Double::sum);
	}
}
