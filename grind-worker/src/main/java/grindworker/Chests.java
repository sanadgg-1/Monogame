package grindworker;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/** Opens chests, barrels and shulker boxes for jobs, one at a time. */
public final class Chests {
	public enum State { OPENING, OPEN, FAILED }

	private static final int TIMEOUT = 60;

	private final Minecraft client = Minecraft.getInstance();
	private final Clicker clicker;
	private final Clicks clicks;
	private BlockPos opening;
	private int openingFor;
	private boolean clicked;
	private AbstractContainerMenu menu;

	Chests(Clicker clicker, Clicks clicks) {
		this.clicker = clicker;
		this.clicks = clicks;
	}

	public static boolean isChest(BlockState state) {
		return state.getBlock() instanceof ChestBlock || state.getBlock() instanceof BarrelBlock || state.getBlock() instanceof ShulkerBoxBlock;
	}

	/** The half of a double chest that stands for both. */
	public static BlockPos main(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) != ChestType.LEFT) return pos;
		return pos.relative(ChestBlock.getConnectedDirection(state));
	}

	/** Whether the open screen belongs to a job. */
	public boolean isBusy() {
		return opening != null;
	}

	/** Call every tick until it is no longer opening. What is in it can then be trusted. */
	public State open(BlockPos pos) {
		LocalPlayer player = client.player;
		if (!pos.equals(opening)) {
			opening = pos;
			openingFor = 0;
			clicked = false;
			menu = null;
		}
		if (player.containerMenu != player.inventoryMenu) {
			if (menu != player.containerMenu) {
				menu = player.containerMenu;
				clicks.sync();
				return State.OPENING;
			}
			return clicks.ready() ? State.OPEN : State.OPENING;
		}
		if (clicked && Pulse.isStalled()) return State.OPENING;
		if (++openingFor > TIMEOUT) return fail();
		if (!clicked) {
			switch (clicker.click(pos)) {
				case HIDDEN -> {
					return fail();
				}
				case CLICKED -> clicked = true;
				case TURNING -> {}
			}
		}
		return State.OPENING;
	}

	private State fail() {
		opening = null;
		return State.FAILED;
	}

	public void close() {
		if (opening != null && client.player != null && client.player.containerMenu != client.player.inventoryMenu) client.player.closeContainer();
		opening = null;
		menu = null;
	}

	public List<Slot> contents() {
		Inventory bag = client.player.getInventory();
		return client.player.containerMenu.slots.stream().filter(slot -> slot.container != bag).toList();
	}

	/** The 36 slots the player carries. */
	public List<Slot> carried() {
		Inventory bag = client.player.getInventory();
		return client.player.containerMenu.slots.stream().filter(slot -> slot.container == bag && slot.getContainerSlot() < Inventory.INVENTORY_SIZE).toList();
	}

	/** Whether a slot in this list has room for at least a part of the stack. */
	public static boolean hasRoom(List<Slot> slots, ItemStack stack) {
		return slots.stream().anyMatch(slot -> slot.mayPlace(stack) && (!slot.hasItem() || ItemStack.isSameItemSameComponents(slot.getItem(), stack) && slot.getItem().getCount() < slot.getMaxStackSize(slot.getItem())));
	}
}
