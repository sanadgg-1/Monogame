package gsetrunner.test;

import gsetrunner.PartHelp;
import gsetrunner.Spot;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/** The macro has to know how many emeralds there really are, whatever the screen shows and wherever others lie. */
@SuppressWarnings("UnstableApiUsage")
public final class EmeraldClientTest extends RunTest {
	private static final BlockPos WOOD = new BlockPos(-10, 101, -6);
	private static final BlockPos STASH = new BlockPos(8, 101, -8);
	private static final BlockPos ROBBED = new BlockPos(13, 101, -8);
	private static final BlockPos ENDER = new BlockPos(6, 101, -8);
	private static final BlockPos FAR = new BlockPos(150, 101, 0);
	private static final Set<String> COUNTS = Set.of("Wood", "Emeralds", "Trades", "Books");
	private static final int LIES = 3;

	/** Shows trades that it does not do, the way it goes when somebody else was quicker or a plugin says no. */
	private static final class Liar extends Villager {
		int lies = LIES;

		Liar(Level level) {
			super(EntityTypes.VILLAGER, level);
		}

		@Override
		public void openTradingScreen(Player player, Component name, int level) {
			getOffers().forEach(MerchantOffer::resetUses);
			super.openTradingScreen(player, name, level);
			if (lies-- > 0) getOffers().forEach(MerchantOffer::setToOutOfStock);
		}
	}

	private int trusted;
	private int wrong;
	private int longest;
	private int far;
	private String example = "";

	@Override
	protected void run() {
		joined(() -> {
			fresh();
			chest(WOOD, Blocks.CHEST, false, new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64));
			ItemStack box = new ItemStack(Items.SHULKER_BOX);
			box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.EMERALD, 64))));
			chest(STASH, Blocks.CHEST, true, new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.EMERALD, 10), box);
			chest(ROBBED, Blocks.CHEST, true, new ItemStack(Items.EMERALD, 40), new ItemStack(Items.BREAD));
			set(ENDER, Blocks.ENDER_CHEST);
			onServer(() -> player().getEnderChestInventory().setItem(0, new ItemStack(Items.EMERALD, 64)));
			open(ENDER);
			command("effect give @p minecraft:slow_falling 10 0 true");
			command("tp @p 148.5 104 0.5");
			context.waitTicks(20);
			command("fill 140 100 -10 160 100 10 minecraft:smooth_quartz");
			command("fill 140 101 -10 160 108 10 minecraft:air");
			command("tp @p 148.5 101 0.5");
			context.waitTicks(20);
			chest(FAR, Blocks.CHEST, true, new ItemStack(Items.EMERALD, 64));
			command("tp @p 0.5 101 0.5");
			context.waitTicks(40);
			// Somebody was there.
			onServer(() -> put(ROBBED, 0, ItemStack.EMPTY));

			Liar liar = server.computeOnServer(s -> {
				Liar villager = new Liar(level());
				villager.setPos(-3.5, 101, 7.5);
				villager.setNoAi(true);
				villager.setVillagerXp(500);
				villager.setVillagerData(villager.getVillagerData().withProfession(registries, VillagerProfession.FLETCHER).withLevel(5));
				MerchantOffers offers = new MerchantOffers();
				offers.add(buys(32, Items.STICK));
				villager.setOffers(offers);
				level().addFreshEntity(villager);
				return villager;
			});
			for (int i = 0; i < 6; i++) villager(-0.5 + 2 * i, 9.5, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK));
			villager(5.5, 5.5, VillagerProfession.LIBRARIAN, 5, sells(11, book(Enchantments.UNBREAKING, 3), 12));
			villager(7.5, 5.5, VillagerProfession.LIBRARIAN, 5, sells(14, book(Enchantments.PROTECTION, 4), 12));
			villager(9.5, 5.5, VillagerProfession.LIBRARIAN, 5, sells(6, new ItemStack(Items.BOOKSHELF), 12));
			set(new BlockPos(12, 101, -4), Blocks.ANVIL);
			kit(2, helmet());
			give(new ItemStack(Items.COOKED_BEEF, 16), new ItemStack(Items.DIAMOND_AXE), new ItemStack(Items.EMERALD, 3));
			onServer(() -> player().setExperienceLevels(60));
			context.runOnClient(client -> {
				PartHelp.forgetPlaces();
				PartHelp.place(Spot.WOOD, WOOD);
				PartHelp.place(Spot.VILLAGERS, new BlockPos(0, 101, 4));
				PartHelp.place(Spot.WORKSHOP, new BlockPos(13, 101, -2));
				PartHelp.place(Spot.STASH, STASH);
			});
			context.waitTicks(20);
			startRun();
			await("a run with emeralds that are not there", 9000, () -> {
				compare();
				far = Math.max(far, context.computeOnClient(client -> tracker().outOfReach("minecraft:emerald")));
			});
			System.out.println("RESULT log out of reach " + far);
			System.out.println("RESULT log compared " + trusted + " ticks, wrong in " + wrong + ", the longest time " + longest + " " + example);
			check("compared often enough", () -> trusted > 200);
			check("counts what is really there, not what the screen showed", () -> longest <= 60);
			check("knows of those that it can't get to", () -> far == 3 * 64);
			check("the fletcher did refuse", () -> server.computeOnServer(s -> liar.lies) < LIES);
			check("both helmets lie in the stash", () -> inChest(STASH, stack -> isLike(stack, helmet())) == 2);
			check("left the box alone", () -> inChest(STASH, stack -> stack.is(Items.SHULKER_BOX)) == 1);
			check("nothing was dropped", () -> dropped(stack -> true) == 0);
		});
	}

	private int streak;

	/** While it buys and sells, and nothing is open or moving, it has to count what the server has. */
	private void compare() {
		int[] sums = context.computeOnClient(client -> client.player.containerMenu == client.player.inventoryMenu && COUNTS.contains(PartHelp.stage()) ? PartHelp.sums() : null);
		if (sums == null) return;
		int real = server.computeOnServer(s -> player().getInventory().getNonEquipmentItems().stream().filter(stack -> stack.is(Items.EMERALD)).mapToInt(ItemStack::getCount).sum()) + inChest(STASH, stack -> stack.is(Items.EMERALD)) + inChest(ROBBED, stack -> stack.is(Items.EMERALD)) + inChest(WOOD, stack -> stack.is(Items.EMERALD));
		trusted++;
		if (sums[1] == real) {
			streak = 0;
			return;
		}
		wrong++;
		if (++streak > longest) {
			longest = streak;
			example = "(it says " + sums[1] + ", there are " + real + ")";
		}
	}
}
