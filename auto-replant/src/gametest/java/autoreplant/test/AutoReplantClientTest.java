package autoreplant.test;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Saplings back where every kind of tree stood. */
@SuppressWarnings("UnstableApiUsage")
public final class AutoReplantClientTest extends TreeTest {
	@Override
	protected void run() {
		joined(() -> {
			thickTrunk("a thick spruce trunk gets four saplings from the backpack");
			growsBack();
			heldDown();
			onlySquares();
			touchingTrees();
			widePatch();
			halfGrown();
			oneTree();
			otherTrees();
			missingSaplings();
			leftAlone();
			ownPillar();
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

	/** One spruce sapling alone would become a thin tree. */
	private void onlySquares() {
		context.waitTicks(50);
		for (int logs = 1; logs < 4; logs++) {
			List<BlockPos> spots = BASE.subList(0, logs);
			plant(Blocks.SPRUCE_LOG, spots, 4);
			giveSaplings(1, new ItemStack(Items.SPRUCE_SAPLING, 20));
			stand(0.9, 3.4);
			spots.forEach(this::mine);
			context.waitTicks(30);
			eventuallyOnServer(1, "a spruce trunk of " + logs + " gets no sapling", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 0 && has(Items.SPRUCE_SAPLING) == 20);
		}
	}

	/** Two big trees side by side, starting with a log in the middle of them. */
	private void touchingTrees() {
		List<BlockPos> both = new ArrayList<>(BASE);
		BASE.forEach(pos -> both.add(pos.offset(-2, 0, 0)));
		plant(Blocks.SPRUCE_LOG, both, 3);
		giveSaplings(1, new ItemStack(Items.SPRUCE_SAPLING, 20));
		stand(0, 3.4);
		for (int row = 0; row < 2; row++) for (int x : new int[] {-1, 0, -2, 1}) mine(TREE.offset(x, 0, row));
		eventuallyOnServer(60, "two big trees side by side get eight saplings", () -> count(both, Blocks.SPRUCE_SAPLING) == 8 && has(Items.SPRUCE_SAPLING) == 12);
	}

	/** Big trees without a gap between them, more than one can see from the first log. */
	private void widePatch() {
		List<BlockPos> patch = new ArrayList<>();
		for (int x = -14; x < 14; x++) for (int z = 0; z < 8; z++) patch.add(TREE.offset(x, 0, z));
		for (int first = 0; first < 2; first++) {
			String test = "a wide patch, starting " + (first == 0 ? "left" : "right");
			plant(Blocks.SPRUCE_LOG, List.of(), 0);
			onServer(() -> patch.forEach(pos -> level().setBlockAndUpdate(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState())));
			onServer(() -> patch.forEach(pos -> {
				for (int up = 0; up < 3; up++) level().setBlockAndUpdate(pos.above(up), Blocks.SPRUCE_LOG.defaultBlockState());
			}));
			context.waitTicks(5);
			giveSaplings(1, new ItemStack(Items.SPRUCE_SAPLING, 20));
			stand(0.9, 3.4);
			for (int row = 0; row < 2; row++) for (int x : new int[] {first, 1 - first}) mine(TREE.offset(x, 0, row));
			eventuallyOnServer(60, test + ": the four saplings stand where the tree was", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 4 && has(Items.SPRUCE_SAPLING) == 16);
			context.waitTicks(20);
			eventuallyOnServer(1, test + ": and nowhere else", () -> count(patch, Blocks.SPRUCE_SAPLING) == 4);
		}
		giveSaplings(1, new ItemStack(Items.SPRUCE_SAPLING, 64));
		onServer(() -> patch.forEach(pos -> {
			for (int up = 0; up < 3; up++) level().setBlockAndUpdate(pos.above(up), Blocks.AIR.defaultBlockState());
		}));
		stand(0.9, 5.2);
		eventuallyOnServer(60, "trees that a plugin takes from the patch too are planted as full squares", () -> count(patch, Blocks.SPRUCE_SAPLING) >= 8 && count(patch, Blocks.SPRUCE_SAPLING) % 4 == 0);
		// Off and on again makes it forget the patch.
		press("key.autoreplant.toggle");
		press("key.autoreplant.toggle");
	}

	/** Three trunks and a sapling in one square, and only saplings in the next one. */
	private void halfGrown() {
		List<BlockPos> patch = new ArrayList<>();
		for (int x = 0; x < 4; x++) for (int z = 0; z < 2; z++) patch.add(TREE.offset(x, 0, z));
		BlockPos young = TREE.offset(0, 0, 1);
		plant(Blocks.SPRUCE_LOG, List.of(), 0);
		onServer(() -> patch.forEach(pos -> {
			level().setBlockAndUpdate(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState());
			boolean log = pos.getX() < TREE.getX() + 2 && !pos.equals(young);
			level().setBlockAndUpdate(pos, (log ? Blocks.SPRUCE_LOG : Blocks.SPRUCE_SAPLING).defaultBlockState());
			if (log) level().setBlockAndUpdate(pos.above(), Blocks.SPRUCE_LOG.defaultBlockState());
		}));
		context.waitTicks(5);
		giveSaplings(1, new ItemStack(Items.SPRUCE_SAPLING, 20));
		stand(0.9, 3.4);
		for (BlockPos pos : List.of(TREE.offset(1, 0, 1), TREE, TREE.offset(1, 0, 0))) {
			// The axe may already have gone on with the one behind.
			if (server.computeOnServer(s -> level().getBlockState(pos).is(Blocks.SPRUCE_LOG))) mine(pos);
		}
		eventuallyOnServer(60, "a square that has not grown in one corner is filled up again", () -> count(patch, Blocks.SPRUCE_SAPLING) == 8 && has(Items.SPRUCE_SAPLING) == 17);
		onServer(() -> patch.forEach(pos -> level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState())));
		press("key.autoreplant.toggle");
		press("key.autoreplant.toggle");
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
		context.waitTicks(40);
		eventuallyOnServer(1, "two saplings are not enough for a big spruce", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 0 && has(Items.SPRUCE_SAPLING) == 2);
		context.takeScreenshot("missing-saplings");
		onServer(() -> player().getInventory().add(new ItemStack(Items.SPRUCE_SAPLING, 5)));
		eventuallyOnServer(40, "plants all four once the player picks some up", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 4 && has(Items.SPRUCE_SAPLING) == 3);

		plant(Blocks.JUNGLE_LOG, BASE, 2);
		giveSaplings(3, new ItemStack(Items.JUNGLE_SAPLING), new ItemStack(Items.JUNGLE_SAPLING));
		BASE.forEach(this::mine);
		eventuallyOnServer(40, "other thick trunks get what there is", () -> count(BASE, Blocks.JUNGLE_SAPLING) == 2 && has(Items.JUNGLE_SAPLING) == 0);
		onServer(() -> player().getInventory().add(new ItemStack(Items.JUNGLE_SAPLING, 5)));
		eventuallyOnServer(40, "and the rest once the player picks some up", () -> count(BASE, Blocks.JUNGLE_SAPLING) == 4 && has(Items.JUNGLE_SAPLING) == 3);
	}

	private void leftAlone() {
		context.waitTicks(50);
		giveSaplings(1, new ItemStack(Items.OAK_SAPLING, 64));
		stand(0.5, 3.8);

		plant(Blocks.OAK_LOG, List.of(TREE), 1);
		onServer(() -> level().setBlockAndUpdate(TREE.below(), Blocks.STONE.defaultBlockState()));
		mine(TREE);
		context.waitTicks(30);
		eventuallyOnServer(1, "nothing on stone", () -> level().getBlockState(TREE).isAir());

		plant(Blocks.STRIPPED_OAK_LOG, List.of(TREE), 1);
		mine(TREE);
		context.waitTicks(30);
		eventuallyOnServer(1, "nothing for stripped logs", () -> level().getBlockState(TREE).isAir());

		plant(Blocks.OAK_LOG, List.of(TREE), 0);
		onServer(() -> level().setBlockAndUpdate(TREE, Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X)));
		mine(TREE);
		context.waitTicks(30);
		eventuallyOnServer(1, "nothing for logs on their side", () -> level().getBlockState(TREE).isAir());

		plant(Blocks.OAK_LOG, List.of(TREE), 1);
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(3);
		mine(TREE);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(30);
		eventuallyOnServer(1, "nothing while sneaking", () -> level().getBlockState(TREE).isAir() && has(Items.OAK_SAPLING) == 64);
	}

	/** Logs to climb on beside a tree, and after them a real tree on the same spot. */
	private void ownPillar() {
		BlockPos beside = TREE.offset(1, 0, 0);
		plant(Blocks.OAK_LOG, List.of(TREE), 4);
		giveSaplings(2, new ItemStack(Items.OAK_SAPLING, 64), new ItemStack(Items.OAK_LOG, 8));
		stand(0.9, 3.4);
		onServer(() -> player().getInventory().setItem(5, new ItemStack(Items.OAK_LOG, 8)));
		context.waitTicks(5);
		for (int up = 0; up < 2; up++) {
			BlockPos below = beside.above(up - 1);
			context.runOnClient(client -> {
				int selected = client.player.getInventory().getSelectedSlot();
				client.player.getInventory().setSelectedSlot(5);
				client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(below.above()), Direction.UP, below, false));
				client.player.getInventory().setSelectedSlot(selected);
			});
		}
		eventuallyOnServer(20, "the player puts two logs beside a tree", () -> count(List.of(beside, beside.above()), Blocks.OAK_LOG) == 2);
		context.waitTicks(60);
		mine(beside.above());
		mine(beside);
		context.waitTicks(30);
		eventuallyOnServer(1, "logs that the player placed get no sapling", () -> level().getBlockState(beside).isAir() && has(Items.OAK_SAPLING) == 64);
		mine(TREE);
		eventuallyOnServer(40, "the tree beside them still gets one", () -> count(List.of(TREE), Blocks.OAK_SAPLING) == 1 && level().getBlockState(beside).isAir());
		context.waitTicks(60);
		plant(Blocks.OAK_LOG, List.of(beside), 1);
		mine(beside);
		eventuallyOnServer(40, "a tree that grew there later counts again", () -> count(List.of(beside), Blocks.OAK_SAPLING) == 1);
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
		halfChopped(Blocks.DARK_OAK_LOG, Items.DARK_OAK_SAPLING);
		eventuallyOnServer(1, "plants the free half when the player walks off", () -> count(BASE, Blocks.DARK_OAK_SAPLING) == 2 && count(BASE, Blocks.DARK_OAK_LOG) == 2);
		halfChopped(Blocks.SPRUCE_LOG, Items.SPRUCE_SAPLING);
		eventuallyOnServer(1, "half a big spruce gets nothing", () -> count(BASE, Blocks.SPRUCE_SAPLING) == 0 && count(BASE, Blocks.SPRUCE_LOG) == 2 && has(Items.SPRUCE_SAPLING) == 64);
	}

	private void halfChopped(Block log, Item sapling) {
		plant(log, BASE, 4);
		giveSaplings(1, new ItemStack(sapling, 64));
		stand(0.9, 3.8);
		mine(BASE.get(0));
		mine(BASE.get(1));
		eventuallyOnServer(1, "waits for the other half while the player stays", () -> count(BASE, Block.byItem(sapling)) == 0);
		context.runOnClient(client -> client.player.setYRot(180));
		context.getInput().holdKey(options -> options.keyUp);
		context.waitTicks(30);
		context.getInput().releaseKey(options -> options.keyUp);
	}

	private void toggle() {
		press("key.autoreplant.toggle");
		plant(Blocks.OAK_LOG, List.of(TREE), 1);
		giveSaplings(1, new ItemStack(Items.OAK_SAPLING, 64));
		stand(0.5, 3.8);
		mine(TREE);
		context.waitTicks(30);
		eventuallyOnServer(1, "does nothing when switched off", () -> level().getBlockState(TREE).isAir());
		press("key.autoreplant.toggle");
	}
}
