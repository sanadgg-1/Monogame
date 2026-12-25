package kittracker;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/** Records containers as the player opens them, and notices when one is gone. */
final class ChestWatcher {
	/** How long the server may take to open a clicked container, in ticks. */
	private static final int OPEN_TIMEOUT = 60;
	private static final int INVENTORY_SLOTS = 36;
	private static final int CHECK_INTERVAL = 10;
	/** Checks in a row before a container counts as gone. Claimed blocks can vanish for a moment when hit. */
	private static final int CHECKS_UNTIL_GONE = 6;

	private final Tracker tracker;
	private Place clicked;
	private int clickedFor;
	private Place open;
	private AbstractContainerMenu openMenu;
	private List<ItemStack> openItems;

	private ClientLevel level;
	private int ticks;
	/** Checks in a row that a container was missing, for those that were there before. */
	private final Map<String, Integer> missing = new HashMap<>();

	ChestWatcher(Tracker tracker) {
		this.tracker = tracker;
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (world.isClientSide()) click(world, hit.getBlockPos());
			return InteractionResult.PASS;
		});
		KitTracker.beforeOthers(this::tick);
	}

	/** Whether the open menu is a real container in the world, and not a server's menu made of items. */
	boolean isOpen(AbstractContainerMenu menu) {
		return open != null && openMenu == menu;
	}

	private void click(Level world, BlockPos pos) {
		clicked = placeAt(world, pos);
		clickedFor = 0;
	}

	/** The container at a position, or null. Both halves of a double chest give the same place. */
	private static Place placeAt(Level world, BlockPos pos) {
		BlockState state = world.getBlockState(pos);
		String dimension = world.dimension().identifier().toString();
		int size;
		if (state.getBlock() instanceof ChestBlock) {
			size = 27;
			if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
				size = 54;
				BlockPos other = ChestBlock.getConnectedBlockPos(pos, state);
				if (other.compareTo(pos) < 0) pos = other;
			}
		} else if (state.getBlock() instanceof EnderChestBlock) {
			dimension = Place.ENDER_CHEST;
			pos = BlockPos.ZERO;
			size = 27;
		} else if (state.getBlock() instanceof BarrelBlock || state.getBlock() instanceof ShulkerBoxBlock) {
			size = 27;
		} else if (state.getBlock() instanceof DispenserBlock) {
			size = 9;
		} else if (state.getBlock() instanceof HopperBlock || state.getBlock() instanceof BrewingStandBlock) {
			size = 5;
		} else {
			return null;
		}
		return new Place(dimension, pos.immutable(), size, state.getBlock().asItem());
	}

	private void tick(Minecraft client) {
		if (client.player == null || tracker.storage() == null) return;
		watchMenu(client.player.containerMenu, client.player.inventoryMenu);
		if (clicked != null && ++clickedFor > OPEN_TIMEOUT) clicked = null;
		if (++ticks % CHECK_INTERVAL == 0) checkPlaces(client);
	}

	private void watchMenu(AbstractContainerMenu menu, AbstractContainerMenu inventory) {
		if (menu != openMenu) {
			finish();
			openMenu = menu;
			if (menu != inventory && clicked != null) {
				if (isStorage(menu) && menu.slots.size() - INVENTORY_SLOTS == clicked.size) {
					open = clicked;
					tracker.highlights().found(open);
				}
				clicked = null;
			}
		}
		// The state id stays 0 until the server has sent what is inside.
		if (open != null && menu.getStateId() != 0) {
			List<ItemStack> items = new ArrayList<>();
			for (int slot = 0; slot < open.size; slot++) {
				ItemStack stack = menu.slots.get(slot).getItem();
				if (!stack.isEmpty()) items.add(stack.copy());
			}
			openItems = menu instanceof BrewingStandMenu brewing ? tracker.afterBrewing(brewing) : items;
			if (remembers(open)) tracker.storage().peek(open, openItems);
		}
	}

	private static boolean isStorage(AbstractContainerMenu menu) {
		return menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu || menu instanceof HopperMenu || menu instanceof DispenserMenu
				|| menu instanceof BrewingStandMenu;
	}

	private boolean remembers(Place place) {
		return tracker.settings().rememberNew || tracker.storage().get(place.id()) != null;
	}

	/** Saves the open container, if any. */
	void finish() {
		if (open != null && openItems != null && remembers(open)) {
			tracker.storage().update(open, openItems);
			missing.remove(open.id());
		}
		open = null;
		openItems = null;
		openMenu = null;
	}

	private void checkPlaces(Minecraft client) {
		if (client.level != level) {
			level = client.level;
			missing.clear();
		}
		String dimension = level.dimension().identifier().toString();
		for (Place place : List.copyOf(tracker.storage().places())) {
			if (!place.dimension.equals(dimension) || !level.hasChunkAt(place.pos)) {
				missing.remove(place.id());
				place.notFound = false;
				continue;
			}
			Place there = placeAt(level, place.pos);
			boolean found = there != null && there.pos.equals(place.pos) && there.size == place.size;
			// Some servers hide buried containers until you uncover them, so only forget one that was
			// visible a moment ago. Otherwise just mark it.
			if (found) {
				missing.put(place.id(), 0);
			} else if (missing.containsKey(place.id()) && missing.merge(place.id(), 1, Integer::sum) >= CHECKS_UNTIL_GONE) {
				missing.remove(place.id());
				tracker.storage().forget(place);
				client.player.sendOverlayMessage(Component.literal("Forgot " + place.displayName() + " at " + place.pos.toShortString() + ", it is gone or changed"));
				continue;
			}
			place.notFound = !found && !missing.containsKey(place.id());
		}
	}
}
