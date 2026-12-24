package kitautopilot.test;

import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.MerchantOffer;

/** Kit Buyer, with every number checked on the server. */
public final class BuyerClientTest extends AutopilotTest {
	@Override
	protected void run() {
		joined(() -> {
			books("buys exactly the books the kit needs");
			sellsFirst();
			shortOfEmeralds();
			emeraldBlocks();
			leavesAlone();
			soldOut();
			addLag(100);
			books("buys books with 200 ms ping");
		});
	}

	private Villager librarian(MerchantOffer... offers) {
		command("kill @e[type=villager]");
		// The old one lies in the way until it has faded.
		context.waitTicks(25);
		return villager(0.5, 6.5, VillagerProfession.LIBRARIAN, 5, offers);
	}

	private ItemStack sword() {
		return enchant(enchant(new ItemStack(Items.DIAMOND_SWORD), Enchantments.SHARPNESS, 5), Enchantments.MENDING, 1);
	}

	/** Clicks once and leaves the rest to the mod. */
	private void click(Villager villager) {
		approach(villager);
		use();
	}

	private void books(String test) {
		Villager librarian = librarian(sells(9, new ItemStack(Items.BOOKSHELF), 12), sells(10, book(Enchantments.MENDING, 1), 12), sells(20, book(Enchantments.SHARPNESS, 5), 12), sells(5, book(Enchantments.LOOTING, 3), 12));
		kit(3, sword());
		give(new ItemStack(Items.EMERALD, 64), new ItemStack(Items.EMERALD, 64), new ItemStack(Items.BOOK, 10), new ItemStack(Items.DIAMOND_SWORD));
		click(librarian);
		eventually(test, 500, () -> server.computeOnServer(s -> has(book(Enchantments.MENDING, 1)) == 3 && has(book(Enchantments.SHARPNESS, 5)) == 3 && has(book(Enchantments.LOOTING, 3)) == 0
				&& has(Items.EMERALD) == 128 - 90 && has(Items.BOOK) == 4 && dropped() == 0) && screenName().isEmpty());
		click(librarian);
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(20);
		eventuallyOnServer(1, test + ", and no more the second time", () -> has(book(Enchantments.MENDING, 1)) == 3 && has(Items.EMERALD) == 38);
		check(test + ": the trades stay open when nothing is needed", () -> screenName().equals("MerchantScreen"));
		close();
	}

	private void sellsFirst() {
		Villager fletcher = librarian(sells(1, new ItemStack(Items.ARROW, 16), 12), buys(32, Items.STICK));
		kit(1, new ItemStack(Items.ARROW, 64));
		give(new ItemStack(Items.STICK, 64), new ItemStack(Items.STICK, 64), new ItemStack(Items.STICK, 64));
		click(fletcher);
		// Stick Trader sells all sticks when it is there. Without it only what the arrows cost.
		boolean stickTrader = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sticktrader");
		eventuallyOnServer(100, "sells sticks and buys the arrows with it", () -> stickTrader ? has(Items.STICK) == 0 : has(Items.ARROW) == 64 && has(Items.STICK) == 64 && has(Items.EMERALD) == 0);
		context.waitTicks(10);
		close();
	}

	private void shortOfEmeralds() {
		Villager librarian = librarian(sells(10, book(Enchantments.MENDING, 1), 12), sells(20, book(Enchantments.SHARPNESS, 5), 12));
		kit(3, sword());
		give(new ItemStack(Items.EMERALD, 25), new ItemStack(Items.BOOK, 10), new ItemStack(Items.DIAMOND_SWORD, 1));
		click(librarian);
		eventuallyOnServer(100, "buys what it can afford", () -> has(book(Enchantments.MENDING, 1)) == 2 && has(Items.EMERALD) == 5 && dropped() == 0);
		context.takeScreenshot("short");
		close();
	}

	private void emeraldBlocks() {
		Villager librarian = librarian(sells(10, book(Enchantments.MENDING, 1), 12), sells(20, book(Enchantments.SHARPNESS, 5), 12));
		kit(3, sword());
		give(new ItemStack(Items.EMERALD, 5), new ItemStack(Items.BOOK, 10), new ItemStack(Items.EMERALD_BLOCK, 64), new ItemStack(Items.DIAMOND_SWORD, 1));
		click(librarian);
		eventuallyOnServer(200, "breaks up emerald blocks and comes back", () -> has(book(Enchantments.MENDING, 1)) == 3 && has(book(Enchantments.SHARPNESS, 5)) == 3 && dropped() == 0
				&& has(Items.EMERALD) + 9 * has(Items.EMERALD_BLOCK) == 5 + 64 * 9 - 90);
		context.waitTicks(5);
		close();
	}

	/** Clicks on the highest price in the settings: its middle, or left and right of it on minus and plus. */
	private void clickLimit(int aside) {
		double middle = context.computeOnClient(client -> {
			int width = client.gui.screen().width;
			return (width + Math.min(width - 16, 420)) / 2.0 - 12 - 36;
		});
		clickAt(middle + aside * 30, 34 + 3 * 34 + 16);
	}

	private int limit() {
		return context.computeOnClient(client -> {
			try {
				var config = Class.forName("kitautopilot.KitAutopilot").getDeclaredMethod("config");
				config.setAccessible(true);
				var field = config.getReturnType().getDeclaredField("buyLimit");
				field.setAccessible(true);
				return field.getInt(config.invoke(null));
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}

	private void leavesAlone() {
		check("there is no price limit at first", () -> limit() == 0);
		Villager librarian = librarian(sells(64, book(Enchantments.MENDING, 1), 12));
		kit(1, sword());
		give(new ItemStack(Items.EMERALD, 64), new ItemStack(Items.BOOK, 10));
		click(librarian);
		eventuallyOnServer(60, "without a limit it pays any price", () -> has(Items.EMERALD) == 0 && has(book(Enchantments.MENDING, 1)) == 1);
		context.waitTicks(5);
		close();

		openScreen("key.kittracker.open");
		clickButton("Autopilot");
		context.waitTicks(3);
		context.takeScreenshot("no-limit");
		clickLimit(-1);
		check("minus goes from no limit to 64", () -> limit() == 64);
		clickLimit(1);
		check("and plus back to no limit", () -> limit() == 0);
		clickLimit(0);
		clickLimit(1);
		context.takeScreenshot("limit-41");
		check("a click on it starts at 40", () -> limit() == 41);
		close();
		give(new ItemStack(Items.EMERALD, 64), new ItemStack(Items.BOOK, 10));
		click(librarian);
		context.waitTicks(20);
		context.takeScreenshot("too-expensive");
		eventuallyOnServer(1, "with a limit it leaves bad prices alone", () -> has(Items.EMERALD) == 64);
		close();
		openScreen("key.kittracker.open");
		clickButton("Autopilot");
		context.waitTicks(3);
		clickLimit(0);
		check("another click takes the limit away again", () -> limit() == 0);
		close();

		librarian = librarian(sells(10, book(Enchantments.MENDING, 1), 12));
		approach(librarian);
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		use();
		context.waitTicks(20);
		context.getInput().releaseKey(options -> options.keyShift);
		eventuallyOnServer(1, "leaves the trades alone when sneaking", () -> has(Items.EMERALD) == 64);
		check("sneaking opens the trades", () -> screenName().equals("MerchantScreen"));
		close();
	}

	private void soldOut() {
		Villager librarian = librarian(sells(10, book(Enchantments.MENDING, 1), 2));
		kit(5, sword());
		give(new ItemStack(Items.EMERALD, 64), new ItemStack(Items.BOOK, 10));
		click(librarian);
		eventuallyOnServer(60, "stops when sold out", () -> has(book(Enchantments.MENDING, 1)) == 2 && has(Items.EMERALD) == 44);
		context.waitTicks(5);
		close();

		ItemStack[] full = new ItemStack[36];
		java.util.Arrays.fill(full, new ItemStack(Items.DIRT, 64));
		full[0] = new ItemStack(Items.EMERALD, 64);
		full[1] = new ItemStack(Items.BOOK, 10);
		librarian = librarian(sells(10, book(Enchantments.MENDING, 1), 12));
		give(full);
		click(librarian);
		context.waitTicks(40);
		eventuallyOnServer(1, "loses nothing with a full inventory", () -> has(Items.EMERALD) + 10 * has(book(Enchantments.MENDING, 1)) == 64 && has(Items.DIRT) == 34 * 64 && dropped() == 0);
		close();
	}
}
