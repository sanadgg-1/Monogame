package gsetrunner.test;

import grindworker.GrindWorker;
import gsetrunner.PartHelp;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.properties.Half;

/** Villagers that are hard to click: in pits, behind posts, crowded together, on the move. */
@SuppressWarnings("UnstableApiUsage")
public final class CellsClientTest extends RunTest {
	@Override
	protected void run() {
		joined(() -> {
			pit();
			post();
			crowd();
			window();
			pen();
			closed();
		});
	}

	private Villager fletcher(double x, double y, double z, boolean moves) {
		Villager villager = villager(x, z, VillagerProfession.FLETCHER, 5, buys(32, Items.STICK));
		onServer(() -> {
			villager.setPos(x, y, z);
			villager.setNoAi(!moves);
		});
		return villager;
	}

	/** Everything solid, with a corridor of one block along z. */
	private void corridor() {
		fresh();
		command("fill -4 97 -8 6 105 12 minecraft:stone_bricks");
		command("fill 0 101 -8 0 103 12 minecraft:air");
		command("tp @p 0.5 101 -6.5 0 0");
	}

	private boolean isOpened(Villager villager) {
		return context.computeOnClient(client -> tracker().traders().get(villager.getUUID()) != null);
	}

	private void visit(String test, int ticks, Villager villager) {
		context.waitTicks(20);
		context.runOnClient(client -> tracker().traders().all().stream().toList().forEach(tracker().traders()::forget));
		BlockPos pos = server.computeOnServer(s -> villager.blockPosition());
		String problem = context.computeOnClient(client -> GrindWorker.worker().start(List.of(PartHelp.visit(villager.getUUID(), pos))));
		if (problem != null) System.out.println("RESULT state could not start: " + problem);
		await(test, ticks);
		context.takeScreenshot(test.replace(' ', '-'));
	}

	/** Its head is just in reach from the very edge of the pit. */
	private void pit() {
		fresh();
		command("fill -4 96 -4 8 99 8 minecraft:stone_bricks");
		command("fill 4 98 4 4 100 4 minecraft:air");
		command("setblock 4 97 4 minecraft:soul_sand");
		Villager deep = fletcher(4.5, 97.875, 4.5, false);
		visit("in a pit", 1300, deep);
		check("opens a villager deep in a pit", () -> isOpened(deep));
		check("did not fall in", () -> server.computeOnServer(s -> player().getY() > 100.9));
	}

	/** Only seen past the post, when the player does not stand in the middle of a block. */
	private void post() {
		corridor();
		command("fill 1 102 2 2 102 2 minecraft:air");
		command("setblock 2 101 2 minecraft:air");
		set(new BlockPos(1, 102, 2), Blocks.COBBLESTONE_WALL.defaultBlockState().setValue(WallBlock.UP, true));
		Villager behind = fletcher(2.5, 101, 2.5, false);
		visit("behind a post", 1300, behind);
		check("opens a villager behind a post", () -> isOpened(behind));
	}

	/** Five in one hole. Those in front are in the way of the others until they move. */
	private void crowd() {
		corridor();
		command("fill 2 101 2 2 102 2 minecraft:air");
		command("setblock 1 102 2 minecraft:air");
		set(new BlockPos(1, 101, 2), Blocks.FLETCHING_TABLE);
		List<Villager> crowd = new ArrayList<>();
		for (int i = 0; i < 5; i++) crowd.add(fletcher(2.35 + i * 0.07, 101, 2.35 + i * 0.07, true));
		int opened = 0;
		for (int i = 0; i < crowd.size(); i++) {
			visit("in a crowd " + (i + 1), 1300, crowd.get(i));
			if (isOpened(crowd.get(i))) opened++;
		}
		System.out.println("RESULT log opened " + opened + " of 5 in one hole");
		int all = opened;
		check("opens those of a crowd that can be seen", () -> all >= 3);
	}

	/** One block higher than the player, behind a trapdoor, with a gap of half a block. */
	private void window() {
		corridor();
		command("fill 2 102 2 2 103 2 minecraft:air");
		set(new BlockPos(1, 102, 2), Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.BOTTOM).setValue(TrapDoorBlock.FACING, Direction.WEST));
		set(new BlockPos(1, 103, 2), Blocks.STONE_BRICK_SLAB);
		Villager high = fletcher(2.5, 102, 2.5, false);
		visit("behind a window", 1300, high);
		check("opens a villager behind a trapdoor and a slab", () -> isOpened(high));
	}

	/** They walk around behind a fence, and nobody can click through one, only over it. */
	private void pen() {
		fresh();
		command("fill 3 101 -3 9 101 3 minecraft:oak_fence");
		command("fill 4 101 -2 8 101 2 minecraft:air");
		List<Villager> pen = new ArrayList<>();
		for (int i = 0; i < 3; i++) pen.add(fletcher(5.5 + i, 101, i - 0.5, true));
		for (int i = 0; i < pen.size(); i++) {
			Villager villager = pen.get(i);
			visit("in a pen " + (i + 1), 1300, villager);
			check("opens villager " + (i + 1) + " that walks around in a pen", () -> isOpened(villager));
		}
		// Now they are too high to look over.
		command("fill 3 102 -3 9 102 3 minecraft:oak_fence");
		command("fill 4 102 -2 8 102 2 minecraft:air");
		Villager shut = pen.get(0);
		visit("behind a high fence", 1300, shut);
		check("says that the fence is in the way", () -> !isOpened(shut) && result().contains("Oak Fence"));
	}

	/** Nobody can click this one, so it has to say why, and soon. */
	private void closed() {
		corridor();
		command("fill 2 101 2 2 102 2 minecraft:air");
		command("fill 1 101 2 1 102 2 minecraft:glass");
		Villager shut = fletcher(2.5, 101, 2.5, false);
		visit("behind glass", 1300, shut);
		check("says what is in the way", () -> !isOpened(shut) && result().contains("Glass"));
	}
}
