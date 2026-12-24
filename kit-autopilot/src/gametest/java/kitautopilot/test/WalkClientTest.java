package kitautopilot.test;

import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

/** Buying while walking past, and the switch for one server. */
public final class WalkClientTest extends AutopilotTest {
	@Override
	protected void run() {
		joined(() -> {
			walk("buys from every villager it walks past");
			offHere();
			addLag(100);
			walk("buys while walking past with 200 ms ping");
		});
	}

	private void walk(String test) {
		command("kill @e[type=villager]");
		context.waitTicks(25);
		Villager mending = villager(-3.5, 2.5, VillagerProfession.LIBRARIAN, 1, sells(9, new ItemStack(Items.BOOKSHELF), 12), sells(10, book(Enchantments.MENDING, 1), 12));
		villager(0.5, 2.5, VillagerProfession.LIBRARIAN, 1, sells(12, book(Enchantments.LOOTING, 3), 12));
		villager(4.5, 2.5, VillagerProfession.LIBRARIAN, 1, sells(20, book(Enchantments.SHARPNESS, 5), 12));
		villager(8.5, 2.5, VillagerProfession.WEAPONSMITH, 5, sells(8, new ItemStack(Items.DIAMOND_SWORD), 3));
		kit(3, enchant(enchant(new ItemStack(Items.DIAMOND_SWORD), Enchantments.SHARPNESS, 5), Enchantments.MENDING, 1));
		give(new ItemStack(Items.EMERALD, 64), new ItemStack(Items.EMERALD, 64), new ItemStack(Items.BOOK, 10));
		walkPast(true);
		onServer(() -> player().teleportTo(-6.5, 101, 0.5));
		context.waitTicks(3);
		context.getInput().lookAt(-90, 0);
		context.getInput().holdKey(options -> options.keyUp);
		for (int i = 0; i < 300 && context.computeOnClient(client -> client.player.getX()) < 10; i++) context.waitTick();
		context.getInput().releaseKey(options -> options.keyUp);
		eventually(test, 40, () -> server.computeOnServer(s -> has(book(Enchantments.MENDING, 1)) == 3 && has(book(Enchantments.SHARPNESS, 5)) == 3 && has(book(Enchantments.LOOTING, 3)) == 0 && has(Items.DIAMOND_SWORD) == 3
				&& has(Items.EMERALD) == 128 - 30 - 60 - 24 && has(Items.BOOK) == 4 && dropped() == 0) && screenName().isEmpty());
		check(test + ", and now knows them all", () -> context.computeOnClient(client -> tracker().traders().all().stream().filter(trader -> !trader.offers.isEmpty()).count()) >= 4);
		context.waitTicks(210);
		onServer(() -> player().teleportTo(mending.getX(), 101, mending.getZ() - 2));
		// It has more trades now. One look at them is fine.
		context.waitTicks(40);
		int[] opened = new int[1];
		for (int i = 0; i < 210; i++) {
			context.waitTick();
			if (!screenName().isEmpty()) opened[0]++;
		}
		check(test + ", and leaves them alone once the plan has everything", () -> opened[0] == 0);
		walkPast(false);
	}

	private void offHere() {
		openScreen("key.kittracker.open");
		clickButton("Autopilot");
		context.waitTicks(3);
		context.takeScreenshot("autopilot-settings");
		// The first row is the switch for this server.
		clickAt(context.computeOnClient(client -> client.gui.screen().width) / 2.0, 50);
		context.takeScreenshot("autopilot-off-here");
		close();
		command("kill @e[type=villager]");
		context.waitTicks(25);
		Villager mending = villager(0.5, 6.5, VillagerProfession.LIBRARIAN, 5, sells(10, book(Enchantments.MENDING, 1), 12));
		kit(1, enchant(new ItemStack(Items.DIAMOND_SWORD), Enchantments.MENDING, 1));
		give(new ItemStack(Items.EMERALD, 64), new ItemStack(Items.BOOK, 10));
		approach(mending);
		use();
		context.waitTicks(20);
		check("off on this server it buys nothing", () -> screenName().equals("MerchantScreen") && carried(Items.EMERALD) == 64);
		close();
		openScreen("key.kittracker.open");
		clickButton("Autopilot");
		context.waitTicks(3);
		clickAt(context.computeOnClient(client -> client.gui.screen().width) / 2.0, 50);
		close();
		approach(mending);
		use();
		eventually("switched on again it buys", 60, () -> carried(Items.EMERALD) == 54);
		close();
	}

	private void walkPast(boolean on) {
		context.runOnClient(client -> {
			try {
				var config = Class.forName("kitautopilot.KitAutopilot").getDeclaredMethod("config");
				config.setAccessible(true);
				var field = config.getReturnType().getDeclaredField("walkPast");
				field.setAccessible(true);
				field.setBoolean(config.invoke(null), on);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}
}
