package grindworker;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

/** Throws bottles o' enchanting at the player's feet until everything with Mending is whole again. */
public final class Mend extends Job {
	private static final int TICKS_BETWEEN = 4;
	/** Experience floats around for a moment before it mends. */
	private static final int LAST_ORBS_TICKS = 60;
	/** Throws no more than are needed while bottles are still in the air. */
	private static final int CARE_FROM = 40;
	private static final int OFFHAND_BUTTON = 40;

	private int thrown;
	private int ticks;
	private int idle;
	/** Where in the bag the item now in the off hand came from, or -1. */
	private int from = -1;

	@Override
	public String name() {
		return "Mend";
	}

	@Override
	public String progress() {
		return count(thrown, "bottle", "bottles") + " thrown, " + count(damage(), "point", "points") + " of damage left";
	}

	private static boolean isWorn(ItemStack stack) {
		return stack.isDamaged() && Hands.level(stack, Enchantments.MENDING) > 0;
	}

	@Override
	protected String begin() {
		if (!hands.has(stack -> stack.is(Items.EXPERIENCE_BOTTLE))) return "you carry no bottles o' enchanting";
		return damage() == 0 ? "nothing with Mending is damaged" : null;
	}

	private int damage() {
		int damage = worn();
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			ItemStack stack = player().getInventory().getItem(i);
			if (isWorn(stack) && !Hands.isLocked(i)) damage += stack.getDamageValue();
		}
		return damage;
	}

	/** Damage on what experience mends right now. */
	private int worn() {
		int damage = 0;
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			ItemStack stack = player().getItemBySlot(slot);
			if (slot != EquipmentSlot.MAINHAND && isWorn(stack)) damage += stack.getDamageValue();
		}
		return damage;
	}

	@Override
	protected void tick() {
		body.look(player().position().add(0, -1, 0));
		ticks++;
		if (!clicks.ready()) return;
		ItemStack offhand = player().getOffhandItem();
		if (!isWorn(offhand)) {
			if (from >= 0) {
				// It is whole. Back to where it was, which also returns what was in the off hand.
				swapOffhand(from);
				from = -1;
				return;
			}
			int next = nextWorn();
			if (next >= 0) {
				swapOffhand(next);
				from = next;
				return;
			}
		}
		if (worn() == 0) {
			if (++idle > 5) finish("everything is whole");
			return;
		}
		if (!hands.has(stack -> stack.is(Items.EXPERIENCE_BOTTLE))) {
			if (++idle > LAST_ORBS_TICKS) finish(damage() == 0 ? "everything is whole" : "the bottles are used up, " + count(damage(), "point", "points") + " of damage left");
			return;
		}
		// The last few points wait for bottles that are still on their way.
		int pause = worn() < CARE_FROM ? 20 : TICKS_BETWEEN;
		if (ticks % pause != 0 || player().getXRot() < 80 || !hands.hold(stack -> stack.is(Items.EXPERIENCE_BOTTLE))) return;
		client.gameMode.useItem(player(), InteractionHand.MAIN_HAND);
		player().swing(InteractionHand.MAIN_HAND, player().getMainHandItem().getInteractAnimation(), false);
		thrown++;
		idle = 0;
	}

	private void finish(String result) {
		done(count(thrown, "bottle", "bottles") + " used, " + result);
	}

	/** Not from the hotbar: things there stay where the player expects them, unless nothing else is left. */
	private int nextWorn() {
		for (int i = Inventory.INVENTORY_SIZE - 1; i >= 0; i--) if (isWorn(player().getInventory().getItem(i)) && !Hands.isLocked(i)) return i;
		return -1;
	}

	private void swapOffhand(int index) {
		Slot slot = player().inventoryMenu.getSlot(index < Inventory.SELECTION_SIZE ? InventoryMenu.USE_ROW_SLOT_START + index : index);
		clicks.swap(slot, OFFHAND_BUTTON);
	}

	@Override
	protected void end() {
		if (from >= 0 && player() != null && player().containerMenu == player().inventoryMenu) swapOffhand(from);
		from = -1;
	}
}
