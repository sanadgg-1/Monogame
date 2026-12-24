package grindworker.test;

import grindworker.Tunnel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;

/** Tunnels through a block of stone with ores, gravel, lava and holes in it. */
@SuppressWarnings("UnstableApiUsage")
public final class TunnelClientTest extends WorkerTest {
	@Override
	protected void run() {
		joined(() -> {
			ores();
			gravel();
			dangers();
			worn();
			fullBag();
		});
	}

	/** A tunnel towards positive x begins at (2, 101, 0). */
	private void rock() {
		fresh(1.5, 0.5, -90);
		command("fill 2 96 -5 30 106 5 minecraft:stone");
		context.waitTicks(3);
	}

	private void tools() {
		give(new ItemStack(Items.STICK), enchant(new ItemStack(Items.DIAMOND_PICKAXE), Enchantments.EFFICIENCY, 5), new ItemStack(Items.TORCH, 16), new ItemStack(Items.COBBLESTONE, 32));
	}

	private void ores() {
		rock();
		// The start is dark too.
		command("fill -3 101 -3 1 104 3 minecraft:stone hollow");
		command("fill -2 101 -2 1 103 2 minecraft:air");
		command("setblock 1 101 0 minecraft:air");
		// In the wall, a vein behind it, in the ceiling, in the floor, and one that nobody can see.
		set(new BlockPos(5, 101, 1), Blocks.DIAMOND_ORE);
		set(new BlockPos(5, 101, 2), Blocks.DIAMOND_ORE);
		set(new BlockPos(8, 103, 0), Blocks.IRON_ORE);
		set(new BlockPos(10, 100, 0), Blocks.COAL_ORE);
		set(new BlockPos(12, 102, 0), Blocks.DIAMOND_ORE);
		set(new BlockPos(14, 102, 3), Blocks.DIAMOND_ORE);
		tools();
		start(() -> new Tunnel(20));
		await("a tunnel of 20 blocks", 1500);
		check("it is 20 long, one wide and two high", () -> blocks(new BlockPos(2, 101, 0), new BlockPos(21, 102, 0), Blocks.STONE) == 0 && isBlock(new BlockPos(22, 101, 0), Blocks.STONE) && isBlock(new BlockPos(15, 101, 1), Blocks.STONE)
				&& isBlock(new BlockPos(15, 103, 0), Blocks.STONE));
		check("it takes the ores it uncovers", () -> carried(Items.DIAMOND) == 3 && carried(Items.RAW_IRON) == 1 && carried(Items.COAL) == 1);
		check("but not the hidden one", () -> isBlock(new BlockPos(14, 102, 3), Blocks.DIAMOND_ORE));
		check("torches light it", () -> blocks(new BlockPos(1, 101, 0), new BlockPos(22, 102, 0), Blocks.WALL_TORCH) + blocks(new BlockPos(1, 101, 0), new BlockPos(22, 102, 0), Blocks.TORCH) >= 1);
		check("the player holds the stick again", () -> server.computeOnServer(s -> player().getMainHandItem().is(Items.STICK)));
	}

	private void gravel() {
		rock();
		command("fill 5 101 0 7 106 0 minecraft:gravel");
		command("fill 10 100 0 10 98 0 minecraft:air");
		tools();
		start(() -> new Tunnel(14));
		await("a tunnel through gravel and over a hole", 1200);
		check("gravel does not stop it", () -> blocks(new BlockPos(2, 101, 0), new BlockPos(15, 102, 0), Blocks.STONE) == 0 && blocks(new BlockPos(2, 101, 0), new BlockPos(15, 102, 0), Blocks.GRAVEL) == 0);
		check("the hole is filled", () -> isBlock(new BlockPos(10, 100, 0), Blocks.COBBLESTONE));
	}

	private void dangers() {
		for (String danger : new String[] {"lava", "water"}) {
			for (int[] at : new int[][] {{8, 103, 0}, {8, 101, 1}, {8, 100, 0}, {8, 101, 0}}) {
				rock();
				command("setblock " + at[0] + " " + at[1] + " " + at[2] + " minecraft:" + danger);
				tools();
				start(() -> new Tunnel(20));
				await(danger + " at " + at[0] + " " + at[1] + " " + at[2], 500);
				check("it stops before " + danger, () -> result().contains(danger + " is next to the way") && server.computeOnServer(s -> player().getHealth() == 20 && player().getX() < 8 && player().getX() > 5)
						&& blocks(new BlockPos(2, 101, 0), new BlockPos(30, 102, 0), Blocks.WATER) + blocks(new BlockPos(2, 101, 0), new BlockPos(30, 102, 0), Blocks.LAVA) <= 1);
			}
		}
	}

	private void worn() {
		rock();
		onServer(() -> {
			ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
			pick.setDamageValue(pick.getMaxDamage() - 16);
			player().getInventory().setItem(0, pick);
		});
		context.waitTicks(5);
		start(() -> new Tunnel(20));
		await("a tunnel with a worn pickaxe", 600);
		check("it stops before the pickaxe breaks", () -> result().contains("not about to break") && server.computeOnServer(s -> player().getInventory().getItem(0).getMaxDamage() - player().getInventory().getItem(0).getDamageValue() == 10));
	}

	private void fullBag() {
		rock();
		onServer(() -> {
			for (int i = 0; i < 36; i++) player().getInventory().setItem(i, new ItemStack(Items.STICK, 64));
			player().getInventory().setItem(0, enchant(new ItemStack(Items.DIAMOND_PICKAXE), Enchantments.EFFICIENCY, 5));
			player().getInventory().setItem(1, ItemStack.EMPTY);
		});
		context.waitTicks(5);
		start(() -> new Tunnel(20));
		await("a tunnel with a full bag", 300);
		check("it says that the bag is full", () -> result().contains("your bag is full"));
	}
}
