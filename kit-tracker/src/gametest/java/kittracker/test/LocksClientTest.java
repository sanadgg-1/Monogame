package kittracker.test;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Field;
import kittracker.KitTracker;
import kittracker.Tracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import testtools.ClientTest;

/** Locked items: every click and key that would move one, a trade that would take it, and joining again. */
public final class LocksClientTest extends ClientTest {
	private static final BlockPos CHEST = new BlockPos(3, 101, 3);
	private static final int BAG = 9;
	private static final int OFFHAND = 40;

	private static Tracker tracker() {
		return KitTracker.tracker();
	}

	@Override
	protected void run() {
		joined(() -> {
			onServer(() -> level().setBlockAndUpdate(CHEST, Blocks.CHEST.defaultBlockState()));
			clicks();
			keys();
			trade();
			after();
		});
		joined(() -> check("the lock is still there after joining again", () -> locked(0)));
	}

	private boolean locked(int index) {
		return context.computeOnClient(client -> tracker().locks().isLocked(index));
	}

	private boolean at(int index, Item item, int count) {
		return server.computeOnServer(s -> player().getInventory().getItem(index).is(item) && player().getInventory().getItem(index).getCount() == count);
	}

	private void inventory() {
		context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
		context.waitTicks(3);
	}

	private void put(int index, ItemStack stack) {
		onServer(() -> player().getInventory().setItem(index, stack));
		context.waitTicks(4);
	}

	private void select(int slot) {
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(slot));
		context.waitTicks(3);
	}

	private void clicks() {
		give(new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.STONE, 20));
		put(BAG, new ItemStack(Items.EMERALD, 10));
		put(BAG + 1, new ItemStack(Items.EMERALD, 5));
		context.runOnClient(client -> tracker().refresh());
		check("an emerald in the bag counts", () -> emeralds() == 15);
		openContainer(CHEST);
		altClick(0);
		altClick(BAG);
		check("Alt and a click lock an item in the hotbar and one in the bag", () -> locked(0) && locked(BAG) && !locked(1));
		check("nothing moved", () -> at(0, Items.DIAMOND_SWORD, 1) && at(BAG, Items.EMERALD, 10));
		context.takeScreenshot("locked");
		check("a locked item does not count for the kits", () -> context.computeOnClient(client -> {
			tracker().refresh();
			return true;
		}) && emeralds() == 5);

		hoverBag(0);
		clickWith(InputConstants.MOD_SHIFT);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyDrop);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keyHotbarSlots[4]);
		context.waitTicks(3);
		context.getInput().pressKey(options -> options.keySwapOffhand);
		context.waitTicks(3);
		check("no click or key in a chest moves it", () -> at(0, Items.DIAMOND_SWORD, 1) && server.computeOnServer(s -> player().containerMenu.getCarried().isEmpty()));

		hoverBag(1);
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(3);
		check("another item cannot be swapped into its slot", () -> at(0, Items.DIAMOND_SWORD, 1) && at(1, Items.STONE, 20));

		// Picks the free emeralds up, and collects all others with the second click.
		hoverBag(BAG + 1);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(4);
		check("a double click does not collect it", () -> at(BAG, Items.EMERALD, 10));
		close();

		openContainer(CHEST);
		hoverBag(1);
		clickWith(InputConstants.MOD_SHIFT);
		check("items that are not locked move as always", () -> at(1, Items.AIR, 0));
		close();
	}

	private int emeralds() {
		return context.computeOnClient(client -> (int) Math.round(tracker().stock().plain().getOrDefault("minecraft:emerald", 0.0)));
	}

	private void keys() {
		select(0);
		context.getInput().pressKey(options -> options.keyDrop);
		context.waitTicks(4);
		check("a locked item is not thrown away", () -> at(0, Items.DIAMOND_SWORD, 1));
		check("and the game says why", () -> overlay().equals("This item is locked"));
		context.getInput().pressKey(options -> options.keySwapOffhand);
		context.waitTicks(4);
		check("it does not go to the other hand", () -> at(0, Items.DIAMOND_SWORD, 1) && at(OFFHAND, Items.AIR, 0));

		// Fills the hotbar, so that a picked block would push the sword out.
		for (int i = 1; i < 9; i++) put(i, new ItemStack(Items.DIRT, i));
		put(20, new ItemStack(Items.CHEST, 3));
		aim(CHEST);
		select(0);
		context.getInput().pressKey(options -> options.keyPickItem);
		context.waitTicks(6);
		check("picking a block does not push it out", () -> at(0, Items.DIAMOND_SWORD, 1) && at(20, Items.CHEST, 3));
		select(1);
		context.getInput().pressKey(options -> options.keyPickItem);
		context.waitTicks(6);
		check("picking a block works on another slot", () -> at(1, Items.CHEST, 3));
		select(2);
		context.getInput().pressKey(options -> options.keyDrop);
		context.waitTicks(4);
		check("other items are still thrown away", () -> at(2, Items.DIRT, 1));
	}

	private void trade() {
		give(new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.EMERALD, 7));
		put(BAG, new ItemStack(Items.EMERALD, 10));
		Villager villager = villager(-3.5, 5.5, VillagerProfession.CLERIC, 2, sells(5, new ItemStack(Items.REDSTONE), 100));
		approach(villager);
		use();
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(5);
		double[] first = context.computeOnClient(client -> new double[] {(client.gui.screen().width - 276) / 2 + 40, (client.gui.screen().height - 166) / 2 + 26});
		clickAt(first[0], first[1]);
		check("a trade that would take locked emeralds does not start", () -> server.computeOnServer(s -> ((MerchantMenu) player().containerMenu).getSlot(0).getItem().isEmpty()) && at(BAG, Items.EMERALD, 10));
		altClick(BAG);
		check("the same unlocks it", () -> !locked(BAG));
		clickAt(first[0], first[1]);
		check("then the trade starts", () -> server.computeOnServer(s -> !((MerchantMenu) player().containerMenu).getSlot(0).getItem().isEmpty()));
		close();
	}

	private void after() {
		give(new ItemStack(Items.DIAMOND_SWORD));
		check("the sword is still locked", () -> locked(0));
		give(new ItemStack(Items.STONE, 3));
		check("something else in the slot is free", () -> !locked(0));
		inventory();
		hoverBag(0);
		clickWith(InputConstants.MOD_SHIFT);
		check("and can be moved", () -> !at(0, Items.STONE, 3));
		close();
		give(new ItemStack(Items.DIAMOND_SWORD));
		check("the lock is back with the sword", () -> locked(0));
	}

	private String overlay() {
		return context.computeOnClient(client -> {
			try {
				Field message = client.gui.hud.getClass().getDeclaredField("overlayMessageString");
				message.setAccessible(true);
				return message.get(client.gui.hud) instanceof Component text ? text.getString() : "";
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}
}
