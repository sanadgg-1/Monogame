package kitautopilot;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import kittracker.Offer;
import kittracker.plan.Keys;
import kittracker.plan.Method;
import kittracker.plan.Planner.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.BlastFurnaceMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.SmokerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipePropertySet;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Smelts what the plan asks for in every furnace, blast furnace and smoker within reach. */
final class Smelter extends Rounds {
	private static final int SMELT_TICKS = 200;
	/** Which number of a furnace says how long it still burns. */
	private static final int BURNS_FOR = 0;
	/** Items one of these smelts, best to use first. */
	private static final List<Map.Entry<Item, Integer>> FUELS = List.of(Map.entry(Items.COAL, 8), Map.entry(Items.CHARCOAL, 8), Map.entry(Items.COAL_BLOCK, 80),
			Map.entry(Items.DRIED_KELP_BLOCK, 20), Map.entry(Items.BLAZE_ROD, 12));

	/** What each furnace is making, so the others do not make the same again. */
	private final Map<Station, Batch> batches = new HashMap<>();

	private record Batch(String output, int count) {}

	Smelter(Config config, Clicks clicks) {
		super(config, clicks, "Auto Smelter", "furnace", "smelting", "items");
	}

	@Override
	boolean isOn() {
		return config.smelter;
	}

	@Override
	boolean handles(AbstractContainerMenu menu) {
		return menu instanceof AbstractFurnaceMenu;
	}

	@Override
	Predicate<BlockState> block() {
		return state -> state.is(Blocks.FURNACE) || state.is(Blocks.BLAST_FURNACE) || state.is(Blocks.SMOKER);
	}

	@Override
	Method.Kind kind() {
		return Method.Kind.SMELT;
	}

	@Override
	void stop() {
		super.stop();
		batches.clear();
	}

	private int cookTicks() {
		return menu instanceof BlastFurnaceMenu || menu instanceof SmokerMenu ? SMELT_TICKS / 2 : SMELT_TICKS;
	}

	@Override
	int ticksLeft() {
		AbstractFurnaceMenu furnace = (AbstractFurnaceMenu) menu;
		Slot input = menu.getSlot(AbstractFurnaceMenu.INGREDIENT_SLOT);
		if (!input.hasItem() || !furnace.isLit() && !menu.getSlot(AbstractFurnaceMenu.FUEL_SLOT).hasItem()) return 0;
		// A furnace whose result is something else has no room for this one and stands still.
		return Math.max(1, Math.round((input.getItem().getCount() - furnace.getBurnProgress()) * cookTicks()));
	}

	@Override
	boolean work(Station station, List<Step> steps) {
		boolean changed = false;
		Batch before = batches.remove(station);
		Slot result = menu.getSlot(AbstractFurnaceMenu.RESULT_SLOT);
		if (result.hasItem()) {
			String made = Offer.key(result.getItem());
			// Somebody else's things stay where they are.
			if (before == null && steps.stream().noneMatch(step -> step.output().equals(made))) return false;
			int count = result.getItem().getCount();
			if (!takeOut(result)) return false;
			finished += count;
			changed = true;
		}
		Slot input = menu.getSlot(AbstractFurnaceMenu.INGREDIENT_SLOT);
		if (input.hasItem()) {
			// It ran out of fuel.
			Step step = steps.stream().filter(any -> members(input(any)).contains(Offer.key(input.getItem()))).findFirst().orElse(null);
			int ready = step == null ? 0 : addFuel(input.getItem().getCount());
			if (ready > 0) start(station, step, Math.min(ready, input.getItem().getCount()));
			// What nothing burns for goes back to the player, if it was theirs.
			else if (step == null || before == null || !takeOut(input)) return changed;
			return true;
		}
		if (!KitAutopilot.tracker().settings().countInventory) {
			problem = "switch on Count inventory in the Storage tab first";
			return changed;
		}
		// A furnace leaves what a blast furnace or smoker does in half the time for last.
		for (Step step : steps.stream().sorted(Comparator.comparing(this::isFasterElsewhere)).toList()) {
			// The plan counts what was just taken out a moment later.
			int underway = batches.values().stream().filter(batch -> batch.output().equals(step.output())).mapToInt(Batch::count).sum()
					+ (before != null && before.output().equals(step.output()) ? before.count() : 0);
			int missing = (int) Math.ceil(step.missing()) - underway;
			if (missing <= 0) continue;
			Predicate<ItemStack> usable = stack -> members(input(step)).contains(Offer.key(stack)) && accepts(blockOf(menu), stack);
			Slot from = Slots.find(Slots.carried(menu), usable);
			if (from == null) {
				if (Slots.find(Slots.carried(menu), stack -> members(input(step)).contains(Offer.key(stack))) == null) problem = "need " + KitAutopilot.name(input(step));
				continue;
			}
			// Every idle one gets a share, the fast ones twice as much.
			int shares = stations.entrySet().stream().filter(other -> !other.getValue().busy).map(other -> Minecraft.getInstance().level.getBlockState(other.getKey()))
					.filter(other -> accepts(other, from.getItem())).mapToInt(Smelter::speed).sum();
			int count = Math.min(Math.min(from.getItem().getCount(), 64), Math.ceilDiv(missing * speed(blockOf(menu)), Math.max(speed(blockOf(menu)), shares)));
			count = Math.min(count, addFuel(count));
			if (count == 0) return changed;
			clicks.movePart(from, input, count);
			start(station, step, count);
			return true;
		}
		return changed;
	}

	private boolean isFasterElsewhere(Step step) {
		if (speed(blockOf(menu)) > 1) return false;
		Slot from = Slots.find(Slots.carried(menu), stack -> members(input(step)).contains(Offer.key(stack)));
		return from != null && stations.keySet().stream().map(Minecraft.getInstance().level::getBlockState).anyMatch(other -> speed(other) > 1 && accepts(other, from.getItem()));
	}

	private static int speed(BlockState furnace) {
		return furnace.is(Blocks.FURNACE) ? 1 : 2;
	}

	private void start(Station station, Step step, int count) {
		batches.put(station, new Batch(step.output(), count));
		problem = "";
		waitFor(station, count * cookTicks());
	}

	private static String input(Step step) {
		return step.method().inputs().entrySet().stream().filter(input -> input.getValue() >= 1).findFirst().orElseThrow().getKey();
	}

	private static Set<String> members(String key) {
		return Set.copyOf(Keys.isChoice(key) ? KitAutopilot.tracker().methods().members(key) : List.of(key));
	}

	private static BlockState blockOf(AbstractContainerMenu menu) {
		return (menu instanceof BlastFurnaceMenu ? Blocks.BLAST_FURNACE : menu instanceof SmokerMenu ? Blocks.SMOKER : Blocks.FURNACE).defaultBlockState();
	}

	private static boolean accepts(BlockState furnace, ItemStack stack) {
		ResourceKey<RecipePropertySet> inputs = furnace.is(Blocks.BLAST_FURNACE) ? RecipePropertySet.BLAST_FURNACE_INPUT
				: furnace.is(Blocks.SMOKER) ? RecipePropertySet.SMOKER_INPUT : RecipePropertySet.FURNACE_INPUT;
		return Minecraft.getInstance().level.recipeAccess().propertySet(inputs).test(stack);
	}

	/** Puts in just enough fuel for this many items, counting what still burns. @return for how many there is enough */
	private int addFuel(int items) {
		int ready = ((AbstractFurnaceMenu) menu).data.get(BURNS_FOR) / cookTicks();
		Slot slot = menu.getSlot(AbstractFurnaceMenu.FUEL_SLOT);
		// Somebody else's fuel. It will do.
		if (slot.hasItem() && FUELS.stream().noneMatch(fuel -> slot.getItem().is(fuel.getKey()))) return items;
		for (Map.Entry<Item, Integer> fuel : FUELS) {
			if (ready >= items) break;
			if (slot.hasItem() && !slot.getItem().is(fuel.getKey())) continue;
			int missing = Math.min(Math.ceilDiv(items - ready, fuel.getValue()), 64) - slot.getItem().getCount();
			while (missing > 0) {
				Slot from = Slots.find(Slots.carried(menu), stack -> stack.is(fuel.getKey()));
				if (from == null) break;
				int part = Math.min(missing, from.getItem().getCount());
				clicks.movePart(from, slot, part);
				missing -= part;
			}
			if (slot.hasItem()) {
				ready += slot.getItem().getCount() * fuel.getValue();
				break;
			}
		}
		if (ready == 0) problem = "need coal or charcoal as fuel";
		return ready;
	}
}
