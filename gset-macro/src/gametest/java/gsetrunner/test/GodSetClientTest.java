package gsetrunner.test;

import gsetrunner.PartHelp;
import gsetrunner.Spot;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import kittracker.GodSet;
import kittracker.Things;
import kittracker.plan.Gear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Blocks;

/** The real thing: a whole diamond god set, every book from a hall of villagers, with an anvil that wears out. */
@SuppressWarnings("UnstableApiUsage")
public final class GodSetClientTest extends RunTest {
	private static final BlockPos WOOD = new BlockPos(-10, 101, -6);
	private static final BlockPos STASH = new BlockPos(8, 101, -8);
	private static final BlockPos ANVIL = new BlockPos(12, 101, -4);
	private static final BlockPos FARM = new BlockPos(18, 101, 0);
	private static final int BOOKS_EACH = 3;
	private static final int FLETCHERS = 12;

	@Override
	protected void run() {
		joined(() -> {
			fresh();
			List<ItemStack> pieces = server.computeOnServer(s -> GodSet.pieces("diamond", registries));
			Set<Holder<Enchantment>> wanted = new LinkedHashSet<>();
			pieces.forEach(piece -> wanted.addAll(piece.get(DataComponents.ENCHANTMENTS).keySet()));
			System.out.println("RESULT log " + pieces.size() + " pieces with " + wanted.size() + " different enchantments");
			// Two rows, as in a hall.
			List<Villager> fletchers = new ArrayList<>();
			for (int i = 0; i < FLETCHERS; i++) fletchers.add(villager(-12.5 + i * 2, 14.5, VillagerProfession.FLETCHER, 5, buys(24 + i % 3 * 4, Items.STICK)));
			List<MerchantOffer> offers = new ArrayList<>();
			offers.add(sells(4, new ItemStack(Items.BOOKSHELF), 12));
			int index = 0;
			for (Holder<Enchantment> enchantment : wanted) {
				offers.add(sells(2 + index % 5, book(enchantment.unwrapKey().orElseThrow(), enchantment.value().getMaxLevel()), 12));
				if (offers.size() == BOOKS_EACH) {
					villager(-12.5 + index++ * 2, 9.5, VillagerProfession.LIBRARIAN, 5, offers.toArray(MerchantOffer[]::new));
					offers.clear();
				}
			}
			if (!offers.isEmpty()) villager(-12.5 + index * 2, 9.5, VillagerProfession.LIBRARIAN, 5, offers.toArray(MerchantOffer[]::new));

			ItemStack[] logs = new ItemStack[27];
			for (int i = 0; i < logs.length; i++) logs[i] = new ItemStack(i % 2 == 0 ? Items.SPRUCE_LOG : Items.OAK_LOG, 64);
			chest(WOOD, Blocks.BARREL, false, logs);
			ItemStack[] stash = new ItemStack[pieces.size() + 2];
			for (int i = 0; i < pieces.size(); i++) stash[i] = new ItemStack(pieces.get(i).getItem());
			stash[pieces.size()] = new ItemStack(Items.IRON_BLOCK, 12);
			stash[pieces.size() + 1] = new ItemStack(Items.IRON_INGOT, 16);
			chest(STASH, Blocks.CHEST, false, stash);
			set(ANVIL, Blocks.DAMAGED_ANVIL);
			set(ANVIL.east(2), Blocks.CRAFTING_TABLE);
			kit(1, pieces.toArray(ItemStack[]::new));
			give(new ItemStack(Items.COOKED_BEEF, 64), new ItemStack(Items.DIAMOND_AXE));
			context.runOnClient(client -> {
				PartHelp.forgetPlaces();
				PartHelp.place(Spot.WOOD, WOOD);
				PartHelp.place(Spot.VILLAGERS, new BlockPos(0, 101, 11));
				PartHelp.place(Spot.WORKSHOP, new BlockPos(13, 101, -2));
				PartHelp.place(Spot.STASH, STASH);
				PartHelp.place(Spot.XP_FARM, FARM);
			});
			context.waitTicks(20);
			context.takeScreenshot("hall");
			startRun();
			int[] farmed = {0};
			await("a whole god set", 24000, () -> {
				// A farm that needs a minute for thirty levels. The others are tested on their own.
				if (!status().contains("XP: level")) return;
				if (farmed[0]++ % 8 == 0) onServer(() -> player().giveExperiencePoints(9));
			});
			System.out.println("RESULT log needs " + context.computeOnClient(client -> PartHelp.needsYou()) + ", " + farmed[0] + " ticks at the farm");
			for (ItemStack piece : pieces) check("made the " + piece.getItem() + " with all " + Things.enchants(piece).size(), () -> inChest(STASH, stack -> covers(stack, piece)) >= 1);
			check("the kit is complete", () -> result().contains("your kit is ready"));
			check("nothing was dropped", () -> dropped(stack -> true) == 0);
			check("nobody was sold out of a book twice over", () -> inChest(STASH, stack -> stack.is(Items.ENCHANTED_BOOK)) + carried(Items.ENCHANTED_BOOK) == 0);
			context.takeScreenshot("done");
		});
	}

	private static boolean covers(ItemStack stack, ItemStack want) {
		return stack.is(want.getItem()) && Things.of(stack) instanceof Gear made && Things.of(want) instanceof Gear wanted && made.covers(wanted);
	}
}
