package autoreplant.test;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import testtools.ClientTest;

/** Plants trees and chops them with the attack key held down, as a player does. */
@SuppressWarnings("UnstableApiUsage")
abstract class TreeTest extends ClientTest {
	static final BlockPos TREE = new BlockPos(0, 101, 6);
	static final List<BlockPos> BASE = square(TREE);

	private static List<BlockPos> square(BlockPos corner) {
		return List.of(corner, corner.offset(1, 0, 0), corner.offset(0, 0, 1), corner.offset(1, 0, 1));
	}

	/** Clears the area and stacks logs on grass. */
	void plant(Block log, List<BlockPos> base, int height) {
		command("kill @e[type=item]");
		command("fill -6 101 -2 8 125 12 minecraft:air");
		command("fill -6 100 -2 8 100 12 minecraft:grass_block");
		onServer(() -> {
			for (int y = 0; y < height; y++) for (BlockPos pos : base) level().setBlockAndUpdate(pos.above(y), log.defaultBlockState());
		});
		context.waitTicks(5);
	}

	/** An axe in hand, and saplings from this inventory slot on. */
	void giveSaplings(int slot, ItemStack... saplings) {
		give(enchant(new ItemStack(Items.DIAMOND_AXE), Enchantments.EFFICIENCY, 5));
		onServer(() -> {
			player().getInventory().setSelectedSlot(0);
			for (int i = 0; i < saplings.length; i++) player().getInventory().setItem(slot + i, saplings[i].copy());
		});
		context.waitTicks(5);
	}

	void stand(double x, double z) {
		onServer(() -> player().teleportTo(x, 101, z));
		context.waitTicks(10);
	}

	/** Holds the attack key until the block is gone. */
	void mine(BlockPos pos) {
		mine(pos, 0);
	}

	void mine(BlockPos pos, int holdOn) {
		context.getInput().lookAt(pos);
		context.waitTicks(2);
		context.getInput().holdKey(options -> options.keyAttack);
		for (int i = 0; i < 80 && !context.computeOnClient(client -> client.level.getBlockState(pos).isAir()); i++) context.waitTick();
		context.waitTicks(holdOn);
		context.getInput().releaseKey(options -> options.keyAttack);
		context.waitTicks(4);
	}

	void eventuallyOnServer(int ticks, String test, Supplier<Boolean> condition) {
		eventually(test, ticks, () -> server.computeOnServer(s -> condition.get()));
	}

	int has(Item item) {
		return player().getInventory().countItem(item);
	}

	int count(List<BlockPos> spots, Block block) {
		return (int) spots.stream().filter(pos -> level().getBlockState(pos).is(block)).count();
	}

	@Override
	protected String describeState() {
		return server.computeOnServer(s -> BASE.stream().map(pos -> level().getBlockState(pos).toString()).toList() + " at " + player().position() + " holding " + player().getMainHandItem() + " with " + player().getInventory().getNonEquipmentItems().stream().filter(stack -> !stack.isEmpty()).toList());
	}
}
