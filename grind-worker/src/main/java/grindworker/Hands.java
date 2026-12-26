package grindworker;

import java.util.function.IntPredicate;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Gets things from the player's bag into the hand, and the hotbar back in order afterwards. */
public final class Hands {
	private static final int NONE = -1;
	/** Gear that no job wears down as long as the player has a tool of their own. */
	private static Predicate<ItemStack> spared = stack -> false;

	private final Minecraft client = Minecraft.getInstance();
	private final Config config;
	private final Clicks clicks;
	/** For every slot, where its content was when the work began. */
	private final int[] origin = new int[Inventory.INVENTORY_SIZE];
	private int selectedBefore;
	private boolean tidying;

	Hands(Config config, Clicks clicks) {
		this.config = config;
		this.clicks = clicks;
	}

	private Inventory bag() {
		return client.player.getInventory();
	}

	/** Slots that the player locked in Kit Tracker or Sanadian HUD. */
	public static boolean isLocked(int index) {
		return Stream.of("kittracker:locked", "sanadianhud:locked").anyMatch(name -> FabricLoader.getInstance().getObjectShare().get(name) instanceof IntPredicate locked && locked.test(index));
	}

	/** Whether something like this is locked in the bag. The server takes payments and ingredients from any slot. */
	public boolean anyLocked(Predicate<ItemStack> item) {
		return IntStream.range(0, Inventory.INVENTORY_SIZE).anyMatch(i -> !bag().getItem(i).isEmpty() && item.test(bag().getItem(i)) && isLocked(i));
	}

	/** Whether a job may use what is in this slot. A locked tool in the hotbar works from where it is. */
	private boolean isFree(int index) {
		return !isLocked(index) || index < Inventory.SELECTION_SIZE && bag().getItem(index).isDamageableItem();
	}

	/** Leaves this gear alone while there is another tool. Null lifts it. */
	public static void spare(Predicate<ItemStack> gear) {
		spared = gear == null ? stack -> false : gear;
	}

	public static boolean isSpared(ItemStack stack) {
		return spared.test(stack);
	}

	/** What a job eats when the player gets hungry. */
	public static boolean isMeal(ItemStack stack) {
		return Eater.isFood(stack);
	}

	void begin() {
		tidying = false;
		for (int i = 0; i < origin.length; i++) origin[i] = i;
		selectedBefore = bag().getSelectedSlot();
	}

	/** From now on {@link #tidyTick} puts the hotbar back in order. */
	void tidy() {
		tidying = true;
	}

	boolean isTidying() {
		return tidying;
	}

	/** Undoes what the job swapped, a few clicks at a time. */
	void tidyTick() {
		LocalPlayer player = client.player;
		if (!tidying) return;
		// The player looks after their things again.
		if (player == null || player.containerMenu != player.inventoryMenu || client.gui.screen() instanceof AbstractContainerScreen<?>) {
			tidying = false;
			return;
		}
		while (true) {
			int slot = firstMoved();
			if (slot == NONE) {
				tidying = false;
				bag().setSelectedSlot(selectedBefore);
				return;
			}
			if (!clicks.ready()) return;
			// What lies in the hotbar goes home. Things that only changed places in the bag come to the hotbar first.
			if (slot < Inventory.SELECTION_SIZE && origin[slot] != slot) swap(origin[slot] < Inventory.SELECTION_SIZE ? slot : origin[slot], origin[slot] < Inventory.SELECTION_SIZE ? origin[slot] : slot);
			else swap(slot, 0);
		}
	}

	private int firstMoved() {
		for (int i = 0; i < origin.length; i++) if (origin[i] != i) return i;
		return NONE;
	}

	private void swap(int index, int hotbar) {
		clicks.swap(client.player.inventoryMenu.getSlot(index < Inventory.SELECTION_SIZE ? InventoryMenu.USE_ROW_SLOT_START + index : index), hotbar);
		int was = origin[index];
		origin[index] = origin[hotbar];
		origin[hotbar] = was;
	}

	public int count(Predicate<ItemStack> item) {
		int count = 0;
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) if (!bag().getItem(i).isEmpty() && item.test(bag().getItem(i)) && isFree(i)) count += bag().getItem(i).getCount();
		return count;
	}

	/** Where the player carries it, or -1. The hand comes first, then the hotbar. */
	public int find(Predicate<ItemStack> item) {
		ItemStack held = client.player.getMainHandItem();
		return !held.isEmpty() && item.test(held) && isFree(bag().getSelectedSlot()) ? bag().getSelectedSlot() : find(item, 0);
	}

	private int find(Predicate<ItemStack> item, int from) {
		for (int i = from; i < Inventory.INVENTORY_SIZE; i++) if (!bag().getItem(i).isEmpty() && item.test(bag().getItem(i)) && isFree(i)) return i;
		return NONE;
	}

	public boolean has(Predicate<ItemStack> item) {
		return find(item) != NONE;
	}

	public int freeSlots() {
		int free = 0;
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) if (bag().getItem(i).isEmpty()) free++;
		return free;
	}

	/** Takes it in hand. False while that is not possible yet, or when there is none. */
	public boolean hold(Predicate<ItemStack> item) {
		return hold(find(item));
	}

	public boolean hold(int index) {
		if (index == NONE) return false;
		if (index == bag().getSelectedSlot()) return true;
		if (index < Inventory.SELECTION_SIZE) {
			bag().setSelectedSlot(index);
			return true;
		}
		if (!clicks.ready() || client.player.containerMenu != client.player.inventoryMenu) return false;
		int slot = workSlot();
		if (isLocked(slot) || isLocked(index)) {
			client.player.sendOverlayMessage(Component.literal("Unlock one hotbar slot, so that there is room to work with"));
			return false;
		}
		swap(index, slot);
		bag().setSelectedSlot(slot);
		return true;
	}

	/** The hotbar slot whose things the player misses least for a while. */
	private int workSlot() {
		int best = bag().getSelectedSlot();
		int bestWorth = Integer.MAX_VALUE;
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			ItemStack stack = bag().getItem(i);
			int worth = isLocked(i) ? 100 : stack.isEmpty() ? 0 : stack.is(Items.TOTEM_OF_UNDYING) || stack.has(DataComponents.WEAPON) ? 50 : stack.has(DataComponents.FOOD) ? 30 : stack.getMaxStackSize() == 1 ? 20 : 10;
			// The slot in use before others that are worth as much, so only one of them changes.
			if (worth < bestWorth || worth == bestWorth && i == bag().getSelectedSlot()) {
				best = i;
				bestWorth = worth;
			}
		}
		return best;
	}

	// Tools

	/** Whether this tool can take a few more uses without breaking. */
	public boolean isSound(ItemStack stack) {
		return !stack.isDamageableItem() || stack.getMaxDamage() - stack.getDamageValue() > config.spareTool;
	}

	public static int level(ItemStack stack, ResourceKey<Enchantment> enchantment) {
		return Minecraft.getInstance().level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(enchantment).map(holder -> EnchantmentHelper.getItemEnchantmentLevel(holder, stack)).orElse(0);
	}

	/** The best tool for a block that is not about to break, or -1 when only the bare hand is left. */
	int toolFor(BlockState state) {
		// Silk Touch gives the shelf back instead of its books.
		boolean noSilk = state.is(Blocks.BOOKSHELF);
		Predicate<ItemStack> fits = stack -> !(noSilk && level(stack, Enchantments.SILK_TOUCH) > 0) && (!state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state)) && stack.getDestroySpeed(state) > 1;
		// A worn one of the player's does not make it fine to use up the others.
		boolean own = has(fits.and(stack -> !isSpared(stack)));
		int found = best(fits.and(stack -> isSound(stack) && !(own && isSpared(stack))), stack -> {
			int efficiency = level(stack, Enchantments.EFFICIENCY);
			double speed = stack.getDestroySpeed(state) + (efficiency > 0 ? efficiency * efficiency + 1 : 0);
			return speed + level(stack, Enchantments.FORTUNE) * 0.5;
		});
		if (found != NONE || !noSilk || level(client.player.getMainHandItem(), Enchantments.SILK_TOUCH) == 0) return found;
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) if (level(bag().getItem(i), Enchantments.SILK_TOUCH) == 0) return i;
		return NONE;
	}

	public int best(Predicate<ItemStack> item, ToDoubleFunction<ItemStack> worth) {
		int best = NONE;
		double most = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			ItemStack stack = bag().getItem(i);
			if (stack.isEmpty() || !item.test(stack) || !isFree(i)) continue;
			// Things already in the hotbar win a tie.
			double value = worth.applyAsDouble(stack) + (i < Inventory.SELECTION_SIZE ? 0.01 : 0);
			if (value > most) {
				most = value;
				best = i;
			}
		}
		return best;
	}

	public ItemStack get(int index) {
		return index == NONE ? ItemStack.EMPTY : bag().getItem(index);
	}

	/** Whether a block drops something with what the player carries. */
	public boolean canMine(BlockState state) {
		return !state.requiresCorrectToolForDrops() || toolFor(state) != NONE;
	}

	LocalPlayer player() {
		return client.player;
	}
}
