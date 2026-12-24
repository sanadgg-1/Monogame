package autoreplant.test;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SaplingBlock;
import testtools.ClientTest;

/** Chops trees with the attack key held down, as a player does. */
@SuppressWarnings("UnstableApiUsage")
public final class AutoReplantClientTest extends ClientTest {
	private static final BlockPos TREE = new BlockPos(0, 101, 6);
	private static final List<BlockPos> BASE = square(TREE);

	private static List<BlockPos> square(BlockPos corner) {
		return List.of(corner, corner.offset(1, 0, 0), corner.offset(0, 0, 1), corner.offset(1, 0, 1));
	}

	@Override
	protected void run() {
		joined(() -> {
			thickTrunk("a thick spruce trunk gets four saplings from the backpack");
			growsBack();
			heldDown();
			oneTree();
			otherTrees();
			missingSaplings();
			leftAlone();
			fellingPlugin();
			walkingOff();
			toggle();
			addLag(100);
			thickTrunk("works with 200 ms ping");
		});
	}

	private void thickTrunk(String test) {
		plant(Blocks.SPRUCE_LOG, BASE, 8);
		giveSaplings(12, new ItemStack(Items.SPRUCE_SAPLING, 20));
		stand(0.9, 3.4);
		mine(BASE.get(0));
		mine(BASE.get(1));
		eventuallyOnServer(1, test + ": waits while two logs stand", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 0);
		mine(BASE.get(2));
		mine(BASE.get(3));
		eventuallyOnServer(60, test, () -> count(BASE, Blocks.SPRUCE_SAPLING) == 4);
		context.takeScreenshot("replanted");
		context.waitTicks(30);
		eventuallyOnServer(1, test + ": the axe is back in hand and only four are used", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 4 && player().getMainHandItem().is(Items.DIAMOND_AXE)
				&& player().getInventory().getItem(12).is(Items.SPRUCE_SAPLING) && has(Items.SPRUCE_SAPLING) == 16);
	}

	/** With a fast axe the logs behind go too while the key is still down. */
	private void heldDown() {
		plant(Blocks.SPRUCE_LOG, BASE, 8);
		giveSaplings(1, new ItemStack(Items.SPRUCE_SAPLING, 20));
		stand(0.9, 3.4);
		mine(BASE.get(0), 25);
		mine(BASE.get(1), 25);
		eventuallyOnServer(60, "chopping straight through also gets four saplings", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 4 && has(Items.SPRUCE_SAPLING) == 16);
	}

	private void growsBack() {
		onServer(() -> {
			for (int y = 0; y < 8; y++) for (BlockPos pos : BASE) if (y > 0) level().setBlockAndUpdate(pos.above(y), Blocks.AIR.defaultBlockState());
			RandomSource random = RandomSource.create(1);
			for (int i = 0; i < 200 && level().getBlockState(TREE).is(Blocks.SPRUCE_SAPLING); i++) ((SaplingBlock) Blocks.SPRUCE_SAPLING).advanceTree(level(), TREE, level().getBlockState(TREE), random);
		});
		context.waitTicks(10);
		eventuallyOnServer(1, "the four saplings grow into another thick tree", () -> count(BASE, Blocks.SPRUCE_LOG) == 4 && level().getBlockState(TREE.above(8)).is(Blocks.SPRUCE_LOG));
	}

	private void oneTree() {
		plant(Blocks.OAK_LOG, List.of(TREE), 5);
		giveSaplings(3, new ItemStack(Items.SPRUCE_SAPLING, 5), new ItemStack(Items.OAK_SAPLING, 5));
		stand(0.5, 3.8);
		mine(TREE, 20);
		eventuallyOnServer(40, "a thin trunk gets one sapling of its own kind", () -> count(List.of(TREE), Blocks.OAK_SAPLING) == 1 && has(Items.OAK_SAPLING) == 4 && has(Items.SPRUCE_SAPLING) == 5);
		mine(TREE.above());
		eventuallyOnServer(1, "chopping on leaves the sapling alone", () -> count(List.of(TREE), Blocks.OAK_SAPLING) == 1);
		context.waitTicks(40);
		mine(TREE);
		context.waitTicks(60);
		eventuallyOnServer(1, "a sapling the player breaks stays gone", () -> level().getBlockState(TREE).isAir());

		plant(Blocks.OAK_LOG, List.of(TREE), 1);
		give(new ItemStack(Items.DIAMOND_AXE));
		onServer(() -> player().getInventory().setItem(40, new ItemStack(Items.OAK_SAPLING, 2)));
		context.waitTicks(5);
		mine(TREE);
		eventuallyOnServer(40, "uses saplings in the other hand", () -> count(List.of(TREE), Blocks.OAK_SAPLING) == 1 && player().getOffhandItem().getCount() == 1);
	}

	private void otherTrees() {
		record Wood(Block log, Block sapling, Block ground) {}
		for (Wood wood : List.of(new Wood(Blocks.BIRCH_LOG, Blocks.BIRCH_SAPLING, Blocks.GRASS_BLOCK), new Wood(Blocks.JUNGLE_LOG, Blocks.JUNGLE_SAPLING, Blocks.PODZOL),
				new Wood(Blocks.ACACIA_LOG, Blocks.ACACIA_SAPLING, Blocks.DIRT), new Wood(Blocks.CHERRY_LOG, Blocks.CHERRY_SAPLING, Blocks.GRASS_BLOCK),
				new Wood(Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_SAPLING, Blocks.GRASS_BLOCK), new Wood(Blocks.PALE_OAK_LOG, Blocks.PALE_OAK_SAPLING, Blocks.PALE_MOSS_BLOCK),
				new Wood(BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("poplar_log")), BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("poplar_sapling")), Blocks.GRASS_BLOCK),
				new Wood(Blocks.MANGROVE_LOG, Blocks.MANGROVE_PROPAGULE, Blocks.MUD), new Wood(Blocks.CRIMSON_STEM, Blocks.CRIMSON_FUNGUS, Blocks.CRIMSON_NYLIUM), new Wood(Blocks.WARPED_STEM, Blocks.WARPED_FUNGUS, Blocks.WARPED_NYLIUM))) {
			plant(wood.log(), List.of(TREE), 1);
			onServer(() -> level().setBlockAndUpdate(TREE.below(), wood.ground().defaultBlockState()));
			Item sapling = wood.sapling().asItem();
			giveSaplings(2, new ItemStack(sapling, 3));
			stand(0.5, 3.8);
			mine(TREE);
			eventuallyOnServer(40, "replants " + BuiltInRegistries.BLOCK.getKey(wood.log()).getPath(), () -> count(List.of(TREE), wood.sapling()) == 1 && has(sapling) == 2);
		}
	}

	private void missingSaplings() {
		plant(Blocks.SPRUCE_LOG, BASE, 2);
		giveSaplings(3, new ItemStack(Items.SPRUCE_SAPLING), new ItemStack(Items.SPRUCE_SAPLING));
		stand(0.9, 3.4);
		BASE.forEach(this::mine);
		eventuallyOnServer(40, "plants what there is", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 2 && has(Items.SPRUCE_SAPLING) == 0);
		context.takeScreenshot("missing-saplings");
		onServer(() -> player().getInventory().add(new ItemStack(Items.SPRUCE_SAPLING, 5)));
		eventuallyOnServer(40, "plants the rest once the player picks some up", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 4 && has(Items.SPRUCE_SAPLING) == 3);
	}

	private void leftAlone() {
		context.waitTicks(50);
		giveSaplings(1, new ItemStack(Items.SPRUCE_SAPLING, 64));
		stand(0.5, 3.8);

		plant(Blocks.SPRUCE_LOG, List.of(TREE), 1);
		onServer(() -> level().setBlockAndUpdate(TREE.below(), Blocks.STONE.defaultBlockState()));
		mine(TREE);
		context.waitTicks(30);
		eventuallyOnServer(1, "nothing on stone", () -> level().getBlockState(TREE).isAir());

		plant(Blocks.STRIPPED_SPRUCE_LOG, List.of(TREE), 1);
		mine(TREE);
		context.waitTicks(30);
		eventuallyOnServer(1, "nothing for stripped logs", () -> level().getBlockState(TREE).isAir());

		plant(Blocks.SPRUCE_LOG, List.of(TREE), 0);
		onServer(() -> level().setBlockAndUpdate(TREE, Blocks.SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X)));
		mine(TREE);
		context.waitTicks(30);
		eventuallyOnServer(1, "nothing for logs on their side", () -> level().getBlockState(TREE).isAir());

		plant(Blocks.SPRUCE_LOG, List.of(TREE), 1);
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		mine(TREE);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(30);
		eventuallyOnServer(1, "nothing while sneaking", () -> level().getBlockState(TREE).isAir() && has(Items.SPRUCE_SAPLING) == 64);
	}

	/** A plugin takes the whole tree away when one log in the middle breaks. */
	private void fellingPlugin() {
		plant(Blocks.SPRUCE_LOG, BASE, 8);
		giveSaplings(1, new ItemStack(Items.SPRUCE_SAPLING, 64));
		stand(0.9, 3.4);
		mine(TREE.above(2));
		onServer(() -> {
			for (int y = 7; y >= 0; y--) for (BlockPos pos : BASE) level().setBlockAndUpdate(pos.above(y), Blocks.AIR.defaultBlockState());
		});
		eventuallyOnServer(40, "replants when a plugin fells the tree", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 4);
	}

	private void walkingOff() {
		plant(Blocks.SPRUCE_LOG, BASE, 4);
		giveSaplings(1, new ItemStack(Items.SPRUCE_SAPLING, 64));
		stand(0.9, 3.8);
		mine(BASE.get(0));
		mine(BASE.get(1));
		eventuallyOnServer(1, "waits for the other half while the player stays", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 0);
		context.runOnClient(client -> client.player.setYRot(180));
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(30);
		context.getInput().releaseKey(options -> options.keyUp);
		eventuallyOnServer(1, "plants the free half when the player walks off", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 2 && count(BASE, Blocks.SPRUCE_LOG) == 2);
	}

	private void toggle() {
		press("key.autoreplant.toggle");
		plant(Blocks.SPRUCE_LOG, List.of(TREE), 1);
		giveSaplings(1, new ItemStack(Items.SPRUCE_SAPLING, 64));
		stand(0.5, 3.8);
		mine(TREE);
		context.waitTicks(30);
		eventuallyOnServer(1, "does nothing when switched off", () -> level().getBlockState(TREE).isAir());
		press("key.autoreplant.toggle");
	}

	// Helpers

	/** Clears the area and stacks logs on grass. */
	private void plant(Block log, List<BlockPos> base, int height) {
		command("kill @e[type=item]");
		command("fill -6 101 -2 8 125 12 minecraft:air");
		command("fill -6 100 -2 8 100 12 minecraft:grass_block");
		onServer(() -> {
			for (int y = 0; y < height; y++) for (BlockPos pos : base) level().setBlockAndUpdate(pos.above(y), log.defaultBlockState());
		});
		context.waitTicks(5);
	}

	/** An axe in hand, and saplings from this inventory slot on. */
	private void giveSaplings(int slot, ItemStack... saplings) {
		give(enchant(new ItemStack(Items.DIAMOND_AXE), Enchantments.EFFICIENCY, 5));
		onServer(() -> {
			player().getInventory().setSelectedSlot(0);
			for (int i = 0; i < saplings.length; i++) player().getInventory().setItem(slot + i, saplings[i].copy());
		});
		context.waitTicks(5);
	}

	private void stand(double x, double z) {
		onServer(() -> player().teleportTo(x, 101, z));
		context.waitTicks(10);
	}

	/** Holds the attack key until the block is gone. */
	private void mine(BlockPos pos) {
		mine(pos, 0);
	}

	private void mine(BlockPos pos, int holdOn) {
		context.getInput().lookAt(pos);
		context.waitTicks(2);
		context.getInput().holdKey(options -> options.keyAttack);
		for (int i = 0; i < 80 && !context.computeOnClient(client -> client.level.getBlockState(pos).isAir()); i++) context.waitTick();
		context.waitTicks(holdOn);
		context.getInput().releaseKey(options -> options.keyAttack);
		context.waitTicks(4);
	}

	private void eventuallyOnServer(int ticks, String test, Supplier<Boolean> condition) {
		eventually(test, ticks, () -> server.computeOnServer(s -> condition.get()));
	}

	private int has(Item item) {
		return player().getInventory().countItem(item);
	}

	private int count(List<BlockPos> spots, Block block) {
		return (int) spots.stream().filter(pos -> level().getBlockState(pos).is(block)).count();
	}

	@Override
	protected String describeState() {
		return server.computeOnServer(s -> BASE.stream().map(pos -> level().getBlockState(pos).toString()).toList() + " at " + player().position() + " holding " + player().getMainHandItem() + " with " + player().getInventory().getNonEquipmentItems().stream().filter(stack -> !stack.isEmpty()).toList());
	}
}
