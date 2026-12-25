package gsetrunner.test;

import gsetrunner.PartHelp;
import gsetrunner.Spot;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;

/** A trading hall as players build it: a door, a narrow corridor, cells behind workstations, a ladder to a second floor. */
@SuppressWarnings("UnstableApiUsage")
public final class HallClientTest extends RunTest {
	private static final BlockPos WOOD = new BlockPos(-10, 101, -6);
	private static final BlockPos STASH = new BlockPos(8, 101, -8);
	private static final int LOWER = 101;
	private static final int UPPER = 106;

	@Override
	protected void run() {
		joined(() -> {
			fresh();
			command("fill -5 100 5 6 110 21 minecraft:stone_bricks");
			for (int floor : new int[] {LOWER, UPPER}) command("fill 0 " + floor + " 6 1 " + (floor + 2) + " 20 minecraft:air");
			command("setblock 0 101 5 minecraft:oak_door[half=lower,facing=south]");
			command("setblock 0 102 5 minecraft:oak_door[half=upper,facing=south]");
			for (int y = LOWER; y < UPPER; y++) set(new BlockPos(0, y, 20), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH));
			for (int z = 8; z <= 18; z += 5) for (int y : new int[] {LOWER + 3, UPPER + 3}) set(new BlockPos(1, y, z), Blocks.SEA_LANTERN);

			List<Villager> fletchers = new ArrayList<>();
			for (int z = 7; z <= 17; z += 2) fletchers.add(cell(true, LOWER, z, VillagerProfession.FLETCHER, Blocks.FLETCHING_TABLE, buys(32, Items.STICK)));
			for (int z = 7; z <= 11; z += 2) fletchers.add(cell(false, LOWER, z, VillagerProfession.FLETCHER, Blocks.FLETCHING_TABLE, buys(32, Items.STICK)));
			Villager unbreaking = cell(false, LOWER, 15, VillagerProfession.LIBRARIAN, Blocks.LECTERN, sells(11, book(Enchantments.UNBREAKING, 3), 12));
			Villager protection = cell(true, UPPER, 9, VillagerProfession.LIBRARIAN, Blocks.LECTERN, sells(14, book(Enchantments.PROTECTION, 4), 12));
			Villager shelves = cell(false, UPPER, 13, VillagerProfession.LIBRARIAN, Blocks.LECTERN, sells(6, new ItemStack(Items.BOOKSHELF), 12));
			onServer(() -> {
				AbstractMinecart cart = EntityTypes.MINECART.create(level(), EntitySpawnReason.COMMAND);
				cart.setPos(shelves.getX(), shelves.getY(), shelves.getZ());
				level().addFreshEntity(cart);
				shelves.startRiding(cart);
			});

			chest(WOOD, Blocks.CHEST, false, new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64));
			chest(STASH, Blocks.CHEST, false, new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_HELMET));
			set(new BlockPos(12, 101, -4), Blocks.ANVIL);
			kit(2, helmet());
			give(new ItemStack(Items.COOKED_BEEF, 16), new ItemStack(Items.DIAMOND_AXE));
			onServer(() -> player().setExperienceLevels(60));
			context.runOnClient(client -> {
				PartHelp.forgetPlaces();
				PartHelp.place(Spot.WOOD, WOOD);
				PartHelp.place(Spot.VILLAGERS, new BlockPos(0, 101, 12));
				PartHelp.place(Spot.WORKSHOP, new BlockPos(13, 101, -2));
				PartHelp.place(Spot.STASH, STASH);
			});
			context.waitTicks(20);
			startRun();
			boolean[] taken = {false};
			await("a run in a trading hall", 12000, () -> {
				if (taken[0] || !status().contains("sells sticks")) return;
				taken[0] = true;
				context.waitTicks(30);
				context.takeScreenshot("in-the-hall");
			});
			System.out.println("RESULT log needs " + context.computeOnClient(client -> PartHelp.needsYou()));
			check("both helmets lie in the stash", () -> inChest(STASH, stack -> isLike(stack, helmet())) == 2);
			check("got sticks to the fletchers in their cells", () -> fletchers.stream().mapToInt(HallClientTest::uses).sum() >= 50);
			check("got to the librarian behind a lectern", () -> uses(unbreaking) == 2);
			check("got to the one upstairs", () -> uses(protection) == 2);
			check("got to the one in a minecart", () -> uses(shelves) == 2);
			check("nothing was dropped", () -> dropped(stack -> true) == 0);
			check("nobody got out", () -> server.computeOnServer(s -> fletchers.stream().allMatch(villager -> villager.getX() < -1 || villager.getX() > 2)));
		});
	}

	private static int uses(Villager villager) {
		return villager.getOffers().getFirst().getUses();
	}

	/** One block wide and two high, with the workstation in the opening and the head above it. */
	private Villager cell(boolean left, int floor, int z, ResourceKey<VillagerProfession> profession, Block station, MerchantOffer... trades) {
		int x = left ? -2 : 3;
		int front = left ? -1 : 2;
		command("fill " + x + " " + floor + " " + z + " " + x + " " + (floor + 1) + " " + z + " minecraft:air");
		command("setblock " + front + " " + (floor + 1) + " " + z + " minecraft:air");
		set(new BlockPos(front, floor, z), station);
		Villager villager = villager(x + 0.5, z + 0.5, profession, 5, trades);
		onServer(() -> {
			villager.setPos(x + 0.5, floor, z + 0.5);
			villager.setNoAi(false);
		});
		return villager;
	}
}
