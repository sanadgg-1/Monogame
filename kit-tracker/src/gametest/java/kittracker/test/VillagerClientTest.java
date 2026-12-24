package kittracker.test;

import kittracker.GodSet;
import kittracker.KitTracker;
import kittracker.Place;
import kittracker.Tracker;
import kittracker.Trader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import testtools.ClientTest;

/** Remembers villagers, labels them, and lights up what the player is looking for. */
public class VillagerClientTest extends ClientTest {
	private static final BlockPos CHEST = new BlockPos(0, 101, 3);
	private static final BlockPos STAND = new BlockPos(4, 101, 3);
	private static final BlockPos FAR = new BlockPos(25, 101, 3);

	private Villager librarian;
	private Villager fletcher;
	private Villager armorer;

	@Override
	protected void run() {
		joined(() -> {
			context.runOnClient(client -> {
				tracker().kit().lines.clear();
				GodSet.pieces("diamond", tracker().registries()).stream().limit(4).forEach(piece -> tracker().kit().add(piece, 1));
				tracker().kit().wanted = 2;
				tracker().changed();
				tracker().refresh();
			});
			remembersTrades();
			labelsThem();
			listsThem();
			lightsUpChests();
			knowsWhatIsBrewing();
			usesBooksWithTwoEnchantments();
			forgetsThem();
		});
	}

	private void remembersTrades() {
		librarian = villager(0.5, 6.5, VillagerProfession.LIBRARIAN, 5, buys(24, Items.PAPER), sells(5, book(Enchantments.MENDING, 1), 12), sells(9, new ItemStack(Items.BOOKSHELF), 12),
				sells(12, book(Enchantments.PROTECTION, 4), 12), sells(4, new ItemStack(Items.GLASS, 4), 12), sells(20, new ItemStack(Items.NAME_TAG), 12));
		fletcher = villager(2.5, 6.5, VillagerProfession.FLETCHER, 1, buys(32, Items.STICK), sells(1, new ItemStack(Items.ARROW, 16), 12));
		MerchantOffer soldOut = sells(18, new ItemStack(Items.DIAMOND_CHESTPLATE), 3);
		for (int i = 0; i < 3; i++) soldOut.increaseUses();
		armorer = villager(-0.5, 6.5, VillagerProfession.ARMORER, 5, sells(8, new ItemStack(Items.DIAMOND_HELMET), 3), soldOut);
		context.waitTicks(5);
		open(librarian);
		open(fletcher);
		open(armorer);
		Villager second = villager(1.5, 6.5, VillagerProfession.LIBRARIAN, 1, sells(17, book(Enchantments.UNBREAKING, 3), 12));
		open(second);
		check("remembers four villagers", () -> tracker().traders().all().size() == 4 && trader(librarian).offers.size() == 6 && trader(librarian).displayName().equals("Master Librarian"));
		check("knows what the plan wants", () -> trader(librarian).offers.stream().filter(offer -> tracker().timesWanted(offer) > 0).count() == 3
				&& tracker().timesWanted(trader(librarian).offers.get(1)) == 8 && tracker().timesWanted(trader(fletcher).offers.getFirst()) > 20
				&& tracker().timesWanted(trader(armorer).offers.getFirst()) == 2);
		check("sold out", () -> context.computeOnClient(client -> trader(armorer).soldOut(trader(armorer).offers.get(1)) && !trader(armorer).soldOut(trader(armorer).offers.getFirst())));
	}

	private void labelsThem() {
		onServer(() -> player().teleportTo(0.5, 101, 1.5));
		context.waitTicks(10);
		context.getInput().lookAt(new BlockPos(0, 104, 6));
		context.waitTicks(10);
		context.takeScreenshot("labels");
		lookAt(librarian);
		context.waitTicks(10);
		context.takeScreenshot("labels-looked-at");
	}

	private void listsThem() {
		openScreen("key.kittracker.open");
		clickButton("Villagers");
		moveTo(200, 60);
		context.takeScreenshot("villagers");
		type("Search", "mending");
		context.takeScreenshot("villagers-search");
		clickAt(200, 60);
		context.waitTicks(5);
		check("clicking a villager lights it up", () -> screenName().isEmpty() && !tracker().highlights().isEmpty());
		context.takeScreenshot("highlight-villager");
		open(librarian);
		check("found, so it stops glowing", () -> tracker().highlights().isEmpty());
	}

	private void lightsUpChests() {
		command("setblock 0 101 3 minecraft:chest[facing=north]");
		command("setblock 25 101 3 minecraft:chest[facing=north,type=right]");
		command("setblock 24 101 3 minecraft:chest[facing=north,type=left]");
		onServer(() -> {
			put(CHEST, 3, book(Enchantments.MENDING, 1));
			put(CHEST, 4, new ItemStack(Items.DIRT, 64));
			put(FAR, 5, book(Enchantments.MENDING, 1));
		});
		open(CHEST);
		open(FAR);
		onServer(() -> player().teleportTo(0.5, 101, -6.5));
		context.waitTicks(10);
		context.getInput().lookAt(new BlockPos(6, 101, 3));
		openScreen("key.kittracker.open");
		clickButton("Storage");
		type("Search", "mending");
		rightClickAt(200, 60);
		context.waitTicks(5);
		check("lights up every chest with it", () -> screenName().isEmpty() && !tracker().highlights().isEmpty());
		context.takeScreenshot("highlight-chests");
		context.getInput().lookAt(new BlockPos(0, 101, -12));
		context.waitTicks(3);
		context.takeScreenshot("highlight-behind");
		openContainer(CHEST);
		context.takeScreenshot("highlight-in-chest");
		close();
		openScreen("key.kittracker.open");
		clickButton("Plan");
		moveTo(200, 50);
		context.takeScreenshot("plan-tooltip");
		close();
	}

	private void knowsWhatIsBrewing() {
		command("setblock 4 101 3 minecraft:brewing_stand");
		onServer(() -> {
			for (int slot = 0; slot < 3; slot++) put(STAND, slot, PotionContents.createItemStack(Items.POTION, Potions.AWKWARD));
			put(STAND, 3, new ItemStack(Items.BLAZE_POWDER, 2));
			put(STAND, 4, new ItemStack(Items.BLAZE_POWDER, 1));
		});
		open(STAND);
		check("counts a brewing potion as done", () -> count(place(STAND), "minecraft:potion{minecraft:strength}") == 3 && count(place(STAND), "minecraft:blaze_powder") <= 2);
	}

	private void usesBooksWithTwoEnchantments() {
		give(enchant(book(Enchantments.MENDING, 1), Enchantments.UNBREAKING, 3));
		check("plans with a book that has two enchantments", () -> tracker().plan().jobs().stream().anyMatch(job -> job.needs().containsKey("minecraft:enchanted_book{minecraft:mending/1,minecraft:unbreaking/3}"))
				&& tracker().plan().steps().stream().anyMatch(step -> step.output().equals("minecraft:enchanted_book{minecraft:unbreaking/3}") && step.missing() == 7));
		openScreen("key.kittracker.open");
		clickButton("Plan");
		moveTo(200, 100);
		context.getInput().scroll(-50);
		moveTo(200, 200);
		context.takeScreenshot("plan-two-enchantments");
		close();
	}

	private void forgetsThem() {
		onServer(() -> player().teleportTo(0.5, 101, 3.5));
		onServer(() -> fletcher.discard());
		eventually("forgets a villager that is gone", 200, () -> trader(fletcher) == null && tracker().traders().all().size() == 3);
		onServer(() -> librarian.setVillagerData(librarian.getVillagerData().withProfession(level().registryAccess(), VillagerProfession.NONE)));
		eventually("forgets a librarian without a lectern", 60, () -> trader(librarian) == null && trader(armorer) != null);
	}

	private static double count(Place place, String key) {
		return place.stock().plain().getOrDefault(key, 0.0);
	}

	private Place place(BlockPos pos) {
		return tracker().storage().places().stream().filter(place -> !place.isEnderChest() && place.pos.equals(pos)).findFirst().orElseThrow();
	}

	private Trader trader(Villager villager) {
		return tracker().traders().get(villager.getUUID());
	}

	private static Tracker tracker() {
		return KitTracker.tracker();
	}

	@Override
	protected void beforeCheck(Minecraft client) {
		if (tracker().storage() != null) tracker().refresh();
	}

	@Override
	protected String describeState() {
		return "traders=" + tracker().traders().all().stream().map(trader -> trader.displayName() + trader.offers).toList() + " steps=" + tracker().plan().steps();
	}
}
