package kitautopilot;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import kittracker.Offer;
import kittracker.plan.Keys;
import kittracker.plan.Method;
import kittracker.plan.Planner.Step;
import kittracker.plan.Thing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Brews the potions the plan asks for. Opening one stand starts it. From then on it visits every
 * stand within reach when its brew is done, takes the bottles out or adds the next ingredient.
 */
final class Brewer {
	private static final String NAME = "Auto Brewer";
	private static final int BOTTLES = 3;
	private static final int INGREDIENT_SLOT = 3;
	private static final int FUEL_SLOT = 4;
	private static final int BREW_TICKS = 400;
	/** The server may run a little behind. */
	private static final int SPARE_TICKS = 5;
	private static final int OPEN_TIMEOUT = 60;
	private static final double WALKED_OFF = 32;
	private static final Set<String> BOTTLE_ITEMS = Set.of("minecraft:potion", "minecraft:splash_potion", "minecraft:lingering_potion");

	private static final class Stand {
		/** When to look again, or never until something changes. */
		long readyAt;
		boolean brewing;
	}

	private final Config config;
	private final Clicks clicks;
	private final Map<BlockPos, Stand> stands = new HashMap<>();
	private long ticks;
	private boolean active;
	private BlockPos clicked;
	private boolean sneaking;
	private BrewingStandMenu menu;
	private BrewingStandMenu leftOpen;
	private BlockPos opening;
	private int openingFor;
	private int finished;
	private String problem = "";

	Brewer(Config config, Clicks clicks) {
		this.config = config;
		this.clicks = clicks;
	}

	boolean isActive() {
		return active;
	}

	void clicked(BlockPos pos, boolean sneaking) {
		clicked = pos;
		this.sneaking = sneaking;
	}

	void stop() {
		active = false;
		stands.clear();
		menu = null;
		leftOpen = null;
		opening = null;
		finished = 0;
	}

	private void stop(String message) {
		KitAutopilot.say(NAME, (finished == 0 ? "" : finished + " potions done" + (message.isEmpty() ? "" : ", ")) + (finished == 0 && message.isEmpty() ? "done" : message));
		stop();
	}

	void tick(Minecraft client, LocalPlayer player) {
		ticks++;
		if (player.containerMenu instanceof BrewingStandMenu open) {
			if (open == leftOpen) return;
			if (open != menu) {
				menu = open;
				opening = null;
				if (!config.brewer || sneaking || clicked == null) leftOpen = open;
				// Also brings the brewing time, which the server sends last.
				else clicks.sync();
			} else if (clicks.ready()) {
				visit(player);
			}
			return;
		}
		menu = null;
		if (!active) return;
		if (player.isShiftKeyDown()) {
			stop("stopped");
			return;
		}
		if (stands.keySet().stream().noneMatch(pos -> pos.closerToCenterThan(player.position(), WALKED_OFF))) {
			stop("stopped, you walked away");
			return;
		}
		if (player.containerMenu != player.inventoryMenu || client.gui.screen() != null) return;
		if (opening != null) {
			if (++openingFor > OPEN_TIMEOUT) {
				stands.remove(opening);
				opening = null;
			}
			return;
		}
		next();
	}

	/** Opens a stand that is due, or says how long the others take. */
	private void next() {
		if (stands.values().stream().noneMatch(stand -> stand.brewing || stand.readyAt <= ticks)) {
			stop(problem);
			return;
		}
		for (Map.Entry<BlockPos, Stand> entry : stands.entrySet()) {
			if (entry.getValue().readyAt > ticks) continue;
			BlockHitResult hit = Stations.look(entry.getKey());
			if (hit == null) continue;
			opening = entry.getKey();
			openingFor = 0;
			Stations.use(hit);
			clicks.spend();
			return;
		}
		if (ticks % 20 != 0) return;
		long due = stands.values().stream().filter(stand -> stand.readyAt <= ticks).count();
		long brewing = stands.values().stream().filter(stand -> stand.brewing).count();
		long soonest = stands.values().stream().filter(stand -> stand.brewing).mapToLong(stand -> stand.readyAt).min().orElse(ticks);
		if (due > 0) KitAutopilot.say(NAME, due + (due == 1 ? " stand is" : " stands are") + " ready, come back to go on");
		else KitAutopilot.say(NAME, brewing + (brewing == 1 ? " stand" : " stands") + " brewing, next in " + (soonest - ticks + 19) / 20 + " s. Sneak to stop");
	}

	private void visit(LocalPlayer player) {
		BlockPos pos = clicked;
		Stand stand = stands.computeIfAbsent(pos, any -> new Stand());
		stand.brewing = false;
		stand.readyAt = Long.MAX_VALUE;
		KitAutopilot.tracker().refresh();
		List<Step> brews = KitAutopilot.tracker().plan().steps().stream().filter(step -> step.method().kind() == Method.Kind.BREW && step.missing() > 0).toList();
		boolean did = false;
		problem = "";
		if (menu.getBrewingTicks() > 0) {
			stand.brewing = true;
			stand.readyAt = ticks + menu.getBrewingTicks() + SPARE_TICKS;
			did = active || !brews.isEmpty();
		} else if (active || !brews.isEmpty()) {
			did = work(stand, brews);
		}

		if (!did && !active) {
			// Nothing to brew, so this is an ordinary visit.
			if (!brews.isEmpty() && !problem.isEmpty()) KitAutopilot.say(NAME, problem);
			stands.clear();
			leftOpen = menu;
			return;
		}
		if (!active) {
			active = true;
			Stations.inReach(state -> state.is(Blocks.BREWING_STAND)).forEach(hit -> stands.computeIfAbsent(hit.getBlockPos(), any -> new Stand()));
		}
		player.closeContainer();
	}

	/** @return whether anything changed */
	private boolean work(Stand stand, List<Step> brews) {
		List<Slot> bottles = menu.slots.subList(0, BOTTLES);
		boolean changed = false;
		Step step = bottles.stream().filter(Slot::hasItem).map(slot -> next(brews, Offer.key(slot.getItem()))).filter(found -> found != null && ingredient(found) != null).findFirst().orElse(null);
		if (step == null) {
			for (Slot bottle : bottles) {
				if (!bottle.hasItem()) continue;
				boolean done = KitAutopilot.tracker().kit().contents().containsKey(new Thing.Plain(Offer.key(bottle.getItem())));
				clicks.move(bottle);
				if (bottle.hasItem()) {
					problem = "your inventory is full";
					return changed;
				}
				if (done) finished++;
				changed = true;
			}
			// Bottles in the inventory can keep other stands busy.
			if (changed) stands.values().stream().filter(other -> !other.brewing).forEach(other -> other.readyAt = ticks);
			step = fill(brews);
			if (step == null) return changed;
			changed = true;
		}
		if (!addIngredient(step) || !addFuel()) return changed;
		stand.brewing = true;
		stand.readyAt = ticks + (menu.getTotalBrewingTicks() > 0 ? menu.getTotalBrewingTicks() : BREW_TICKS) + SPARE_TICKS;
		return true;
	}

	/** The brew that turns this bottle into something the plan still needs. */
	private static Step next(List<Step> brews, String bottle) {
		return brews.stream().filter(step -> step.method().inputs().containsKey(bottle)).findFirst().orElse(null);
	}

	private static String bottle(Step step) {
		return step.method().inputs().keySet().stream().filter(key -> BOTTLE_ITEMS.contains(Keys.item(key))).findFirst().orElseThrow();
	}

	private static String ingredientKey(Step step) {
		return step.method().inputs().entrySet().stream().filter(input -> input.getValue() >= 1 && !BOTTLE_ITEMS.contains(Keys.item(input.getKey()))).findFirst().orElseThrow().getKey();
	}

	/** Where the ingredient is: already in the stand, carried, or null. */
	private Slot ingredient(Step step) {
		String key = ingredientKey(step);
		List<String> any = Keys.isChoice(key) ? KitAutopilot.tracker().methods().members(key) : List.of(key);
		Slot inStand = menu.getSlot(INGREDIENT_SLOT);
		if (inStand.hasItem() && any.contains(Offer.key(inStand.getItem()))) return inStand;
		Slot carried = Slots.find(Slots.carried(menu), stack -> any.contains(Offer.key(stack)));
		if (carried == null) problem = "need " + KitAutopilot.name(key);
		return carried;
	}

	/** Puts in bottles for the brew that is furthest along, so half-finished potions get done first. */
	private Step fill(List<Step> brews) {
		String missingBottle = "";
		for (Step step : brews.reversed()) {
			String bottle = bottle(step);
			if (Slots.find(Slots.carried(menu), Slots.key(bottle)) == null) {
				missingBottle = bottle;
				continue;
			}
			if (ingredient(step) == null) continue;
			for (int i = 0; i < BOTTLES && menu.slots.subList(0, BOTTLES).stream().anyMatch(slot -> !slot.hasItem()); i++) {
				Slot carried = Slots.find(Slots.carried(menu), Slots.key(bottle));
				if (carried == null) break;
				clicks.move(carried);
			}
			return step;
		}
		if (problem.isEmpty() && !missingBottle.isEmpty()) problem = "need " + KitAutopilot.name(missingBottle);
		return null;
	}

	private boolean addIngredient(Step step) {
		Slot target = menu.getSlot(INGREDIENT_SLOT);
		Slot source = ingredient(step);
		if (source == target) return true;
		if (target.hasItem()) clicks.move(target);
		if (target.hasItem() || source == null || !source.hasItem()) return false;
		clicks.movePart(source, target, 1);
		return true;
	}

	private boolean addFuel() {
		Slot fuel = menu.getSlot(FUEL_SLOT);
		if (menu.getFuel() > 0 || fuel.hasItem()) return true;
		Slot powder = Slots.find(Slots.carried(menu), stack -> stack.is(Items.BLAZE_POWDER));
		if (powder == null) {
			problem = "need Blaze Powder as fuel";
			return false;
		}
		clicks.movePart(powder, fuel, 1);
		return true;
	}
}
