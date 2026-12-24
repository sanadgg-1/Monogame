package sanadianhud.feature;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import sanadianhud.Option;

/** Puts the next stack in your hand when one runs out. It leaves everything alone that decides a fight. */
public final class Refill extends Feature {
	private static final Set<Item> FIGHTING = Set.of(Items.TOTEM_OF_UNDYING, Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.ENDER_PEARL, Items.END_CRYSTAL, Items.RESPAWN_ANCHOR, Items.COBWEB, Items.OBSIDIAN);

	private static final List<TagKey<Item>> TOOLS = List.of(ItemTags.PICKAXES, ItemTags.AXES, ItemTags.SHOVELS, ItemTags.HOES);

	private final Option.Toggle blocks = toggle("blocks", "Blocks", "The next stack when you place the last block", true);
	private final Option.Toggle food = toggle("food", "Food", "The next stack when you eat the last one. Golden apples are left alone", true);
	private final Option.Toggle tools = toggle("tools", "Tools", "Another pickaxe, axe, shovel or hoe when one breaks", true);

	private final Locks locks;
	private ItemStack before = ItemStack.EMPTY;
	private int slotBefore = -1;
	private boolean dropped;

	Refill(Locks locks) {
		super("refill", "Hotbar refill", "When the last item in your hand is used up, the next stack from your inventory takes its place. Never for totems, golden apples, pearls, crystals and other things that decide a fight", true);
		this.locks = locks;
	}

	@Override
	void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.player == null) before = ItemStack.EMPTY;
			else run(this::tick);
		});
	}

	/** The player threw it away on purpose. */
	public void onDrop() {
		dropped = true;
	}

	private void tick() {
		Inventory inventory = client.player.getInventory();
		ItemStack held = inventory.getSelectedItem();
		boolean usable = client.gui.screen() == null && client.player.isAlive() && !client.player.isSpectator() && !client.player.hasInfiniteMaterials();
		// Swapping hands also empties this one.
		boolean usedUp = held.isEmpty() && !before.isEmpty() && inventory.getSelectedSlot() == slotBefore && !dropped && !ItemStack.isSameItem(client.player.getOffhandItem(), before);
		if (usable && usedUp && wanted(before)) next(inventory);
		dropped = false;
		slotBefore = inventory.getSelectedSlot();
		// Only what was in the hand during play counts, not what was put away in a menu.
		before = usable ? inventory.getSelectedItem().copy() : ItemStack.EMPTY;
	}

	private boolean wanted(ItemStack stack) {
		if (FIGHTING.contains(stack.getItem())) return false;
		if (stack.has(DataComponents.FOOD)) return food.on();
		if (isTool(stack)) return tools.on();
		return stack.getItem() instanceof BlockItem && blocks.on();
	}

	private static boolean isTool(ItemStack stack) {
		return TOOLS.stream().anyMatch(stack::is) || stack.is(Items.SHEARS);
	}

	/** Two pickaxes, or two axes, of any material. */
	private static boolean isSameTool(ItemStack one, ItemStack other) {
		return one.is(other.getItem()) || TOOLS.stream().anyMatch(kind -> one.is(kind) && other.is(kind));
	}

	private void next(Inventory inventory) {
		if (client.player.containerMenu != client.player.inventoryMenu || !client.player.inventoryMenu.getCarried().isEmpty()) return;
		boolean tool = isTool(before);
		// The fullest stack, or the tool that lasts longest.
		Comparator<Integer> best = Comparator.comparingInt(slot -> tool ? inventory.getItem(slot).getMaxDamage() - inventory.getItem(slot).getDamageValue() : inventory.getItem(slot).getCount());
		IntStream.range(Inventory.SELECTION_SIZE, Inventory.INVENTORY_SIZE).boxed()
				.filter(slot -> !locks.isLocked(slot) && (tool ? isSameTool(before, inventory.getItem(slot)) : ItemStack.isSameItemSameComponents(inventory.getItem(slot), before)))
				.max(best)
				// Slots 9 to 35 have the same numbers in the player's own menu.
				.ifPresent(slot -> client.gameMode.handleContainerInput(client.player.inventoryMenu.containerId, slot, slotBefore, ContainerInput.SWAP, client.player));
	}
}
