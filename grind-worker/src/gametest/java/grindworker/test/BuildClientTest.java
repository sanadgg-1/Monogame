package grindworker.test;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import grindworker.Build;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import testtools.Schematic;

/** Copies blocks that are hard to place with a schematic, and lets the mod build the copy. */
@SuppressWarnings("UnstableApiUsage")
public final class BuildClientTest extends WorkerTest {
	/** Up to 24 cells of three by three blocks. */
	private static final BlockPos ORIGINAL = new BlockPos(2, 101, -12);
	private static final BlockPos COPY = new BlockPos(2, 101, 3);
	private static final int IN_A_ROW = 8;
	private static final int HELPERS = 8;
	/** Words from the names of the tests to run, or null for all. */
	private static final String CHOSEN = System.getenv("SAMPLES");
	/** What neighbors and time do to a block. */
	private static final Set<String> IGNORED = Set.of("north", "east", "south", "west", "up", "waterlogged", "distance", "in_wall", "triggered", "snowy", "moisture", "power", "powered", "enabled", "stage", "age", "lit", "crafting", "instrument");
	private static final List<IntegerProperty> COUNTS = List.of(BlockStateProperties.LAYERS, BlockStateProperties.CANDLES, BlockStateProperties.PICKLES, BlockStateProperties.EGGS, BlockStateProperties.FLOWER_AMOUNT, BlockStateProperties.SEGMENT_AMOUNT);

	private final Map<BlockPos, BlockState> wanted = new LinkedHashMap<>();

	@Override
	protected void run() {
		if (!Schematic.available()) {
			System.out.println("RESULT state Litematica is missing");
			return;
		}
		joined(() -> {
			context.runOnClient(client -> Schematic.removeAll());
			config(config -> config.blocksPerSecond = 10);
			// Dry farmland turns back into dirt after a while.
			command("gamerule random_tick_speed 0");
			sample("stairs and slabs", "oak_stairs[facing=north]", "oak_stairs[facing=east]", "oak_stairs[facing=south]", "oak_stairs[facing=west]", "stone;0,1,0 oak_stairs[facing=north,half=top]", "stone;1,0,0 oak_stairs[facing=east,half=top]",
					"stone;1,0,0 oak_stairs[facing=west,half=top]", "oak_slab[type=bottom]", "stone;1,0,0 oak_slab[type=top]", "oak_slab[type=double]", "oak_log[axis=y]", "stone;1,0,0 oak_log[axis=x]", "stone;0,0,1 oak_log[axis=z]",
					"stone;0,0,1 oak_stairs[facing=south,half=top]");
			sample("things on walls", "stone;0,0,1 wall_torch[facing=south]", "stone;1,0,0 wall_torch[facing=east]", "torch", "stone;0,0,1 ladder[facing=south]", "stone;0,0,1 stone_button[face=wall,facing=south]", "stone_button[face=floor,facing=north]",
					"stone_button[face=floor,facing=east]", "stone;0,1,0 stone;0,2,0 stone;1,2,0 stone;1,1,0 stone_button[face=ceiling,facing=north]", "stone;1,0,0 oak_wall_sign[facing=east]", "oak_sign[rotation=0]", "oak_sign[rotation=3]", "oak_sign[rotation=11]",
					"stone;0,1,0 lantern[hanging=false]", "stone;0,1,0 stone;0,2,0 stone;1,2,0 stone;1,1,0 lantern[hanging=true]", "stone;1,0,0 tripwire_hook[facing=east]", "stone;0,0,1 white_wall_banner[facing=south]", "white_banner[rotation=6]");
			sample("doors and beds", "oak_door[facing=north,half=lower,hinge=left];0,1,0 oak_door[facing=north,half=upper,hinge=left]", "oak_door[facing=east,half=lower,hinge=right];0,1,0 oak_door[facing=east,half=upper,hinge=right]",
					"oak_door[facing=south,half=lower,hinge=left,open=true];0,1,0 oak_door[facing=south,half=upper,hinge=left,open=true]", "iron_door[facing=west,half=lower,hinge=right];0,1,0 iron_door[facing=west,half=upper,hinge=right]",
					"red_bed[facing=east,part=foot];1,0,0 red_bed[facing=east,part=head]", "0,0,1 red_bed[facing=north,part=foot];0,0,0 red_bed[facing=north,part=head]", "oak_trapdoor[facing=north,half=bottom]", "stone;1,0,0 oak_trapdoor[facing=east,half=top]",
					"oak_trapdoor[facing=west,half=bottom,open=true]", "oak_fence_gate[facing=north]", "oak_fence_gate[facing=east,open=true]", "chest[facing=north,type=single]", "0,0,0 chest[facing=north,type=left];1,0,0 chest[facing=north,type=right]",
					"0,0,0 chest[facing=south,type=right];1,0,0 chest[facing=south,type=left]", "chest[facing=west,type=single];0,0,1 chest[facing=west,type=single]", "ender_chest[facing=south]");
			sample("redstone", "repeater[facing=north,delay=1]", "repeater[facing=east,delay=3]", "comparator[facing=south,mode=subtract]", "comparator[facing=west,mode=compare]", "observer[facing=north]", "observer[facing=down]", "observer[facing=west]",
					"piston[facing=up]", "piston[facing=south]", "sticky_piston[facing=east]", "dispenser[facing=up]", "dispenser[facing=north]", "dropper[facing=up]", "hopper[facing=down]", "stone;1,0,0 hopper[facing=west]", "stone;0,0,1 hopper[facing=north]",
					"crafter[orientation=north_up]", "crafter[orientation=up_south]", "rail[shape=north_south];0,0,1 rail[shape=north_south]", "powered_rail[shape=east_west];1,0,0 powered_rail[shape=east_west]", "note_block[note=5]");
			sample("small things", "white_candle[candles=3]", "snow[layers=4]", "turtle_egg[eggs=2]", "potted_cactus", "flower_pot", "farmland", "dirt_path", "grass_block", "sand;0,1,0 sand", "white_glazed_terracotta[facing=east]", "stone;1,0,0 iron_chain[axis=x]", "iron_chain[axis=y]", "end_rod[facing=up]",
					"stone;0,0,1 end_rod[facing=south]", "anvil[facing=north]", "anvil[facing=east]", "lectern[facing=west]", "furnace[facing=south]", "oak_fence;1,0,0 oak_fence", "glass_pane", "redstone_wire", "grindstone[face=floor,facing=east]", "skeleton_skull[rotation=5]", "grass_block;0,1,0 pink_petals[facing=north,flower_amount=3]");
			String pillar = "stone;0,1,0 stone;0,2,0 stone;1,2,0 ";
			sample("things that look up from below or float", pillar + "observer[facing=up]", pillar + "piston[facing=down]", pillar + "dropper[facing=down]", pillar + "crafter[orientation=down_east]", "1,2,1 glowstone", "1,1,1 oak_stairs[facing=west,half=top]",
					"0,2,0 oak_log[axis=x];1,2,0 oak_log[axis=x];2,2,0 oak_log[axis=x]");
			if (isChosen("house")) house("a house", false);
			if (isChosen("roof")) house("a roof", true);
			if (!isChosen("small")) return;
			clears();
			fetches();
			missing();
			empty();
		});
	}

	// Samples

	/** Sets a block without anything around it noticing. Cells look like "stone;1,0,0 torch 0,1,0 stone". */
	private void draw(String... cells) {
		wanted.clear();
		for (int i = 0; i < cells.length; i++) {
			BlockPos cell = ORIGINAL.offset(i % IN_A_ROW * 3, 0, i / IN_A_ROW * 3);
			BlockPos at = cell;
			for (String part : cells[i].split("[; ]")) {
				if (part.matches("\\d,\\d,\\d")) {
					at = cell.offset(part.charAt(0) - '0', part.charAt(2) - '0', part.charAt(4) - '0');
					continue;
				}
				draw(at, part);
			}
		}
		context.waitTicks(5);
	}

	private void draw(BlockPos pos, String block) {
		BlockState state = server.computeOnServer(s -> {
			try {
				return BlockStateParser.parseForBlock(level().registryAccess().lookupOrThrow(Registries.BLOCK), "minecraft:" + block, false).blockState();
			} catch (CommandSyntaxException e) {
				throw new IllegalArgumentException(block, e);
			}
		});
		wanted.put(pos, state);
		set(pos, state);
	}

	private void draw(int x, int y, int z, String block) {
		draw(ORIGINAL.offset(x, y, z), block);
	}

	private void placeCopy() {
		int height = wanted.keySet().stream().mapToInt(BlockPos::getY).max().orElseThrow() - ORIGINAL.getY();
		context.runOnClient(client -> Schematic.copy(client.level, ORIGINAL, ORIGINAL.offset(23, height, 8), COPY, "test"));
		context.waitTicks(20);
	}

	private List<ItemStack> materials() {
		Map<Item, Integer> items = new LinkedHashMap<>();
		for (BlockState state : wanted.values()) {
			if (state.getValueOrElse(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER) == DoubleBlockHalf.UPPER || state.getValueOrElse(BlockStateProperties.BED_PART, BedPart.FOOT) == BedPart.HEAD) continue;
			Item item = state.getBlock() instanceof FlowerPotBlock ? Items.FLOWER_POT : state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH) || state.is(Blocks.GRASS_BLOCK) ? Items.DIRT : state.getBlock().asItem();
			int count = state.getValueOrElse(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM) == SlabType.DOUBLE ? 2 : 1;
			for (IntegerProperty property : COUNTS) if (state.hasProperty(property)) count = state.getValue(property);
			items.merge(item, count, Integer::sum);
			if (state.getBlock() instanceof FlowerPotBlock pot && pot.getPotted() != Blocks.AIR) items.merge(pot.getPotted().asItem(), 1, Integer::sum);
		}
		List<ItemStack> stacks = new ArrayList<>();
		items.forEach((item, count) -> {
			for (int left = count; left > 0; left -= item.getDefaultMaxStackSize()) stacks.add(new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())));
		});
		if (wanted.values().stream().anyMatch(state -> state.is(Blocks.FARMLAND))) stacks.addAll(List.of(new ItemStack(Items.IRON_HOE), new ItemStack(Items.IRON_SHOVEL)));
		return stacks;
	}

	/** Every place where the copy differs in something that the builder decides. */
	private List<String> differences() {
		return server.computeOnServer(s -> {
			List<String> differences = new ArrayList<>();
			wanted.forEach((pos, state) -> {
				BlockState built = level().getBlockState(pos.subtract(ORIGINAL).offset(COPY));
				if (state.is(Blocks.GRASS_BLOCK) && built.is(Blocks.DIRT)) return;
				if (!isLike(built, state)) differences.add(state + " is " + built);
			});
			return differences;
		});
	}

	private static boolean isLike(BlockState built, BlockState state) {
		if (!built.is(state.getBlock())) return false;
		for (Property<?> property : state.getProperties()) if (!IGNORED.contains(property.getName()) && !built.getValue(property).equals(state.getValue(property))) return false;
		return true;
	}

	private static boolean isChosen(String name) {
		return CHOSEN == null || Arrays.stream(CHOSEN.split(",")).anyMatch(name::contains);
	}

	private void sample(String name, String... cells) {
		if (!isChosen(name)) return;
		fresh(0.5, 0.5, 0);
		draw(cells);
		placeCopy();
		List<ItemStack> materials = materials();
		materials.add(new ItemStack(Items.COBBLED_DEEPSLATE, HELPERS));
		materials.add(new ItemStack(Items.IRON_PICKAXE));
		give(materials.toArray(ItemStack[]::new));
		start(Build::new);
		await(name, 1800);
		context.takeScreenshot("build-" + name.replace(' ', '-'));
		List<String> differences = differences();
		differences.forEach(difference -> System.out.println("RESULT state " + difference));
		check(name + " stand exactly like in the schematic", () -> differences.isEmpty() && result().contains("in place"));
		check(name + ": nothing is left over", () -> carried(stack -> !stack.is(Items.IRON_HOE) && !stack.is(Items.IRON_SHOVEL) && !stack.is(Items.IRON_PICKAXE) && !stack.is(Items.COBBLED_DEEPSLATE)) == 0 && server.computeOnServer(s -> dropped() == 0));
		check(name + ": blocks that helped are gone again", () -> carried(Items.COBBLED_DEEPSLATE) == HELPERS && blocks(COPY.offset(-6, 0, -4), COPY.offset(28, 9, 9), Blocks.COBBLED_DEEPSLATE) == 0);
		context.runOnClient(client -> Schematic.removeAll());
	}

	/**
	 * A small house with a floor, windows, furniture and a roof that can't be reached from the ground, with all materials in chests.
	 *
	 * @param begun whether everything below the roof stands already
	 */
	private void house(String name, boolean begun) {
		fresh(0.5, 0.5, 0);
		wanted.clear();
		int lastX = 8;
		int lastZ = 7;
		int eaves = 4;
		for (int x = 0; x <= lastX; x++) for (int z = 1; z < lastZ; z++) {
			boolean corner = (x == 0 || x == lastX) && (z == 1 || z == lastZ - 1);
			boolean wall = x == 0 || x == lastX || z == 1 || z == lastZ - 1;
			draw(x, 0, z, "stone_bricks");
			for (int y = 1; y <= eaves && wall; y++) {
				if (x == 4 && z == 1 && y < 3) draw(x, y, z, "oak_door[facing=south,hinge=left,half=" + (y == 1 ? "lower]" : "upper]"));
				else if (!corner && y == 2 && (x + z) % 2 == 1) draw(x, y, z, "glass_pane");
				else draw(x, y, z, corner ? "oak_log[axis=y]" : "oak_planks");
			}
		}
		for (int x = 0; x <= lastX; x++) {
			for (int up = 0; up < 4; up++) {
				draw(x, eaves + up, up, "spruce_stairs[facing=south]");
				draw(x, eaves + up, lastZ - up, "spruce_stairs[facing=north]");
				// The gables.
				if (x == 0 || x == lastX) for (int z = up + 1; z < lastZ - up; z++) draw(x, eaves + up, z, "oak_planks");
			}
		}
		draw(1, 1, 5, "chest[facing=north]");
		draw(2, 1, 5, "crafting_table");
		draw(3, 1, 5, "furnace[facing=north]");
		draw(7, 1, 4, "red_bed[facing=south,part=foot]");
		draw(7, 1, 5, "red_bed[facing=south,part=head]");
		draw(1, 3, 3, "wall_torch[facing=east]");
		draw(7, 3, 3, "wall_torch[facing=west]");
		context.waitTicks(5);
		placeCopy();
		if (begun) wanted.forEach((pos, state) -> {
			if (pos.getY() <= ORIGINAL.getY() + eaves && !state.is(Blocks.SPRUCE_STAIRS)) set(pos.subtract(ORIGINAL).offset(COPY), state);
		});
		List<ItemStack> materials = materials();
		List<BlockPos> chests = List.of(new BlockPos(-3, 101, 2), new BlockPos(-3, 101, 5));
		chests.forEach(chest -> set(chest, Blocks.BARREL));
		onServer(() -> {
			for (int i = 0; i < materials.size(); i++) put(chests.get(i % 2), i / 2, materials.get(i));
		});
		give(new ItemStack(Items.DIRT, 64), enchant(new ItemStack(Items.IRON_SHOVEL), Enchantments.EFFICIENCY, 3), new ItemStack(Items.IRON_PICKAXE));
		context.waitTicks(5);
		System.out.println("RESULT state the house has " + wanted.size() + " blocks");
		start(Build::new);
		await(name, 9000);
		command("gamemode spectator @p");
		command("tp @p 6 107 -3 0 25");
		context.waitTicks(10);
		context.takeScreenshot(name.replace("a ", "build-"));
		command("gamemode survival @p");
		List<String> differences = differences();
		differences.stream().limit(20).forEach(difference -> System.out.println("RESULT state " + difference));
		check(name + " stands exactly like in the schematic", differences::isEmpty);
		check(name + ": nothing is left over", () -> server.computeOnServer(s -> dropped()) == 0 && blocks(COPY.offset(-6, 0, -4), COPY.offset(28, 14, 9), Blocks.DIRT) == 0);
		context.runOnClient(client -> Schematic.removeAll());
	}

	private void small(Consumer<BlockPos> before) {
		fresh(0.5, 0.5, 0);
		draw("stone;1,0,0 stone;0,1,0 oak_planks;1,1,0 oak_planks");
		placeCopy();
		before.accept(COPY);
		context.waitTicks(5);
	}

	// Everything around it

	private void clears() {
		small(copy -> set(copy, Blocks.DIRT));
		give(new ItemStack(Items.STONE, 5), new ItemStack(Items.OAK_PLANKS, 5), enchant(new ItemStack(Items.DIAMOND_SHOVEL), Enchantments.EFFICIENCY, 3));
		start(Build::new);
		await("a building with a wrong block in it", 300);
		check("wrong blocks stay and are reported", () -> isBlock(COPY, Blocks.DIRT) && result().contains("1 place has another block, the first at 2 101 3"));
		config(config -> config.clearFirst = true);
		start(Build::new);
		await("the same with clearing", 300);
		check("wrong blocks go when the player wants that", () -> differences().isEmpty());
		config(config -> config.clearFirst = false);
		context.runOnClient(client -> Schematic.removeAll());
	}

	private void fetches() {
		BlockPos barrel = new BlockPos(-3, 101, 3);
		BlockPos chest = new BlockPos(-3, 101, -2);
		small(copy -> {
			set(barrel, Blocks.BARREL);
			set(chest, Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
			onServer(() -> {
				put(barrel, 3, new ItemStack(Items.STONE, 64));
				put(barrel, 4, new ItemStack(Items.DIAMOND, 64));
				put(chest, 3, new ItemStack(Items.OAK_PLANKS, 1));
				put(chest, 9, new ItemStack(Items.OAK_PLANKS, 1));
			});
		});
		start(Build::new);
		await("a building with the materials in chests", 600);
		check("it brings the materials itself", () -> differences().isEmpty() && carried(Items.DIAMOND) == 0);
		check("and takes no more than it needs from a full chest", () -> server.computeOnServer(s -> ((Container) level().getBlockEntity(barrel)).countItem(Items.DIAMOND)) == 64);
		context.runOnClient(client -> Schematic.removeAll());
	}

	private void missing() {
		small(copy -> {});
		give(new ItemStack(Items.STONE, 1), new ItemStack(Items.OAK_PLANKS, 1));
		start(Build::new);
		await("a building without enough materials", 300);
		check("it says what is missing", () -> result().contains("2 of 4 blocks in place. You still need") && result().contains("1 Oak Planks") && result().contains("1 Stone"));
		context.runOnClient(client -> Schematic.removeAll());
	}

	private void empty() {
		fresh(0.5, 0.5, 0);
		start(Build::new);
		await("building without a schematic", 20);
		check("it says that a schematic is needed", () -> result().contains("load a schematic in Litematica"));
	}
}
