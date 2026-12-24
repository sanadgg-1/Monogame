package kitautopilot;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import kittracker.Offer;
import kittracker.plan.Keys;
import kittracker.plan.Method;
import kittracker.plan.Planner.Step;
import kittracker.plan.Thing;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Brews the potions the plan asks for. */
final class Brewer extends Rounds {
	private static final int BOTTLES = 3;
	private static final int INGREDIENT_SLOT = 3;
	private static final int FUEL_SLOT = 4;
	private static final int BREW_TICKS = 400;
	private static final Set<String> BOTTLE_ITEMS = Set.of("minecraft:potion", "minecraft:splash_potion", "minecraft:lingering_potion");

	Brewer(Config config, Clicks clicks) {
		super(config, clicks, "Auto Brewer", "stand", "brewing", "potions");
	}

	@Override
	boolean isOn() {
		return config.brewer;
	}

	@Override
	boolean handles(AbstractContainerMenu menu) {
		return menu instanceof BrewingStandMenu;
	}

	@Override
	Predicate<BlockState> block() {
		return state -> state.is(Blocks.BREWING_STAND);
	}

	@Override
	Method.Kind kind() {
		return Method.Kind.BREW;
	}

	private BrewingStandMenu stand() {
		return (BrewingStandMenu) menu;
	}

	@Override
	int ticksLeft() {
		return stand().getBrewingTicks();
	}

	@Override
	boolean work(Station station, List<Step> brews) {
		List<Slot> bottles = menu.slots.subList(0, BOTTLES);
		boolean changed = false;
		Step step = bottles.stream().filter(Slot::hasItem).map(slot -> next(brews, Offer.key(slot.getItem()))).filter(found -> found != null && ingredient(found) != null).findFirst().orElse(null);
		if (step == null) {
			for (Slot bottle : bottles) {
				if (!bottle.hasItem()) continue;
				boolean done = KitAutopilot.tracker().kit().contents().containsKey(new Thing.Plain(Offer.key(bottle.getItem())));
				if (!takeOut(bottle)) return changed;
				if (done) finished++;
				changed = true;
			}
			if (changed) checkOthersAgain();
			step = fill(brews);
			if (step == null) return changed;
			changed = true;
		}
		if (!addIngredient(step) || !addFuel()) return changed;
		waitFor(station, stand().getTotalBrewingTicks() > 0 ? stand().getTotalBrewingTicks() : BREW_TICKS);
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
		if (stand().getFuel() > 0 || fuel.hasItem()) return true;
		Slot powder = Slots.find(Slots.carried(menu), stack -> stack.is(Items.BLAZE_POWDER));
		if (powder == null) {
			problem = "need Blaze Powder as fuel";
			return false;
		}
		clicks.movePart(powder, fuel, 1);
		return true;
	}
}
