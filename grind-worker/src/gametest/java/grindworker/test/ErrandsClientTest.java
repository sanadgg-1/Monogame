package grindworker.test;

import grindworker.Fish;
import grindworker.GoTo;
import grindworker.GrindWorker;
import grindworker.Job;
import grindworker.Mend;
import grindworker.Pickup;
import grindworker.PutAway;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/** Go to, Put away, Mend, Fish, and when a job has to stop. */
@SuppressWarnings("UnstableApiUsage")
public final class ErrandsClientTest extends WorkerTest {
	@Override
	protected void run() {
		joined(() -> {
			picksUp();
			if ("pickup".equals(System.getenv("SAMPLES"))) return;
			flat();
			maze();
			tight();
			chasm();
			stops();
			eats();
			putAway();
			putAwayFar();
			mend();
			fish();
			screen();
			strictServer();
		});
	}

	private boolean isAt(double x, double y, double z, double within) {
		return server.computeOnServer(s -> player().position().distanceTo(new Vec3(x, y, z)) <= within);
	}

	/** Collects sticks around the player, and nothing else. */
	private static final class Collect extends Job {
		private final BlockPos around = new BlockPos(12, 101, 0);
		private Pickup pickup;

		@Override
		public String name() {
			return "Collect";
		}

		@Override
		public String progress() {
			return "collects";
		}

		@Override
		protected String begin() {
			pickup = new Pickup(walker, hands);
			return null;
		}

		@Override
		protected void tick() {
			if (!pickup.collect(around, 14, stack -> stack.is(Items.STICK))) done("everything it can get to");
		}
	}

	/** Things at the edges of low nooks, where the player only gets next to them. */
	private void picksUp() {
		fresh(0.5, 0.5, -90);
		int count = server.computeOnServer(s -> {
			int dropped = 0;
			for (int x = 3; x <= 21; x += 3) {
				for (int z = -6; z <= 6; z += 3) {
					// A block at head height keeps the player out.
					level().setBlock(new BlockPos(x, 102, z), Blocks.STONE.defaultBlockState(), 3);
					double across = dropped % 5 * 0.24 + 0.02;
					double along = dropped / 5 % 5 * 0.24 + 0.02;
					ItemEntity item = new ItemEntity(level(), x + across, 101, z + along, new ItemStack(Items.STICK), 0, 0, 0);
					level().addFreshEntity(item);
					dropped++;
				}
			}
			return dropped;
		});
		context.waitTicks(5);
		start(Collect::new);
		await("picking up " + count + " things", 700);
		check("everything is picked up", () -> carried(Items.STICK) == count && server.computeOnServer(s -> dropped()) == 0);
	}

	private void flat() {
		fresh(0.5, 0.5, 90);
		start(() -> new GoTo("the far end", new BlockPos(25, 101, 8)));
		await("a walk on flat ground", 200);
		check("it arrives", () -> isAt(25.5, 101, 8.5, 2.2) && result().equals("Go to the far end: you are at the far end"));
	}

	/** Through a door and up some stairs. */
	private void maze() {
		fresh(0.5, 0.5, 0);
		command("fill 6 101 -12 6 104 12 minecraft:bricks");
		for (DoubleBlockHalf half : DoubleBlockHalf.values()) set(new BlockPos(6, half == DoubleBlockHalf.LOWER ? 101 : 102, 9), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.HALF, half));
		command("fill 14 101 -12 30 103 12 minecraft:bricks");
		for (int i = 0; i < 3; i++) set(new BlockPos(11 + i, 101 + i, -6), Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));
		for (int i = 1; i < 3; i++) command("fill " + (11 + i) + " 101 -6 " + (11 + i) + " " + (100 + i) + " -6 minecraft:stone");
		start(() -> new GoTo("the roof", new BlockPos(22, 104, 5)));
		await("a walk through a door and up the stairs", 500);
		check("it is on the roof", () -> isAt(22.5, 104, 5.5, 2.2));
		check("the door is closed again", () -> server.computeOnServer(s -> !level().getBlockState(new BlockPos(6, 101, 9)).getValue(BlockStateProperties.OPEN)));
	}

	/** Starts that are not in the middle of a block, and thin things in the way. */
	private void tight() {
		// In the doorway of a closed iron door, with the way behind it.
		fresh(0.5, 0.5, -90);
		for (DoubleBlockHalf half : DoubleBlockHalf.values()) {
			set(new BlockPos(3, half == DoubleBlockHalf.LOWER ? 101 : 102, 0), Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST).setValue(DoorBlock.HALF, half));
		}
		command("tp @p 3.5 101 0.5 -90 0");
		context.waitTicks(5);
		start(() -> new GoTo("behind the iron door", new BlockPos(9, 101, 0)));
		await("a walk out of a doorway", 200);
		check("it goes around a closed iron door", () -> isAt(9.5, 101, 0.5, 2.2));
		fresh(0.5, 0.5, -90);
		command("fill 4 101 -12 5 101 11 minecraft:turtle_egg[eggs=4]");
		start(() -> new GoTo("behind the turtle eggs", new BlockPos(9, 101, 0)));
		await("a walk around turtle eggs", 400);
		check("it steps on no turtle egg", () -> isAt(9.5, 101, 0.5, 2.2) && blocks(new BlockPos(4, 101, -12), new BlockPos(5, 101, 11), Blocks.TURTLE_EGG) == 48);
		// On the low half of stairs.
		fresh(0.5, 0.5, 0);
		command("fill -3 101 4 3 101 8 minecraft:stone");
		for (int x = -3; x <= 3; x++) set(new BlockPos(x, 101, 3), Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
		command("tp @p 0.5 101.5 3.15 0 0");
		context.waitTicks(5);
		start(() -> new GoTo("the top", new BlockPos(2, 102, 7)));
		await("a walk from the low half of stairs", 150);
		check("it gets up from there", () -> isAt(2.5, 102, 7.5, 2.2));
		command("tp @p 0.5 101.5 3.15 0 0");
		context.waitTicks(5);
		start(() -> new GoTo("the ground", new BlockPos(0, 101, -6)));
		await("a walk down from the low half of stairs", 150);
		check("it gets down from there", () -> isAt(0.5, 101, -5.5, 2.2));
	}

	/** A deep hole with a detour, and lava. */
	private void chasm() {
		fresh(0.5, 0.5, -90);
		command("fill 5 100 -12 10 100 10 minecraft:air");
		command("fill 14 100 -10 15 100 12 minecraft:lava");
		context.waitTicks(5);
		start(() -> new GoTo("the other side", new BlockPos(20, 101, 0)));
		await("a walk around a chasm and lava", 700);
		check("it gets to the other side unhurt", () -> isAt(20.5, 101, 0.5, 2.2) && server.computeOnServer(s -> player().getHealth() == 20));
		fresh(0.5, 0.5, -90);
		command("fill 5 100 -12 10 100 12 minecraft:air");
		start(() -> new GoTo("nowhere", new BlockPos(20, 101, 0)));
		await("a walk without a way", 400);
		check("it says that there is no way", () -> result().contains("I can't find a safe way") && server.computeOnServer(s -> player().getY() >= 101));
	}

	private void stops() {
		fresh(-10.5, 0.5, -90);
		start(() -> new GoTo("the far end", new BlockPos(28, 101, 0)));
		context.waitTicks(20);
		check("it is on its way", this::isBusy);
		context.getInput().holdKeyFor(options -> options.keyLeft, 3);
		check("a movement key stops it", () -> !isBusy() && result().contains("you moved"));
		start(() -> new GoTo("the far end", new BlockPos(28, 101, 0)));
		context.waitTicks(10);
		onServer(() -> player().hurtServer(level(), level().damageSources().cactus(), 2));
		context.waitTicks(5);
		check("getting hurt stops it", () -> !isBusy() && result().contains("something hurt you"));
		onServer(() -> player().setHealth(6));
		context.waitTicks(5);
		check("a hurt player does not start", () -> context.computeOnClient(client -> GrindWorker.worker().start(List.of(new GoTo("x", BlockPos.ZERO)))) != null && !isBusy());
		onServer(() -> player().setHealth(20));
		context.waitTicks(5);
		start(() -> new GoTo("the far end", new BlockPos(28, 101, 0)));
		context.waitTicks(10);
		press("key.grindworker.menu");
		check("its key stops it", () -> !isBusy() && screenName().isEmpty());
		openScreen("key.grindworker.menu");
		check("and opens the list when it is idle", () -> screenName().equals("WorkerScreen"));
		context.takeScreenshot("screen");
		press("key.grindworker.menu");
		check("and closes it", () -> screenName().isEmpty());
	}

	private void eats() {
		fresh(-10.5, 0.5, -90);
		onServer(() -> {
			player().getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
			player().getInventory().setItem(12, new ItemStack(Items.BREAD, 5));
			player().getInventory().setItem(13, new ItemStack(Items.GOLDEN_APPLE, 5));
			player().getFoodData().setFoodLevel(10);
			player().getFoodData().setSaturation(0);
		});
		context.waitTicks(5);
		start(() -> new GoTo("the far end", new BlockPos(28, 101, 0)));
		await("a walk with an empty stomach", 600);
		check("it eats bread, no golden apples", () -> carried(Items.GOLDEN_APPLE) == 5 && carried(Items.BREAD) < 5 && server.computeOnServer(s -> player().getFoodData().getFoodLevel() > 14));
		check("and everything is where it was", () -> server.computeOnServer(s -> player().getInventory().getItem(0).is(Items.IRON_SWORD) && player().getInventory().getItem(12).is(Items.BREAD)));
	}

	private void putAway() {
		fresh(0.5, 0.5, 0);
		BlockPos chest = new BlockPos(0, 101, 3);
		BlockPos barrel = new BlockPos(3, 101, 1);
		BlockPos other = new BlockPos(-2, 101, 2);
		set(chest, Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
		set(barrel, Blocks.BARREL);
		set(other, Blocks.CHEST);
		onServer(() -> {
			put(chest, 0, new ItemStack(Items.COBBLESTONE, 10));
			put(barrel, 5, new ItemStack(Items.DIAMOND, 1));
			put(other, 5, new ItemStack(Items.WHEAT, 1));
			player().getInventory().setItem(0, new ItemStack(Items.COBBLESTONE, 64));
			player().getInventory().setItem(10, new ItemStack(Items.COBBLESTONE, 64));
			player().getInventory().setItem(11, new ItemStack(Items.COBBLESTONE, 30));
			player().getInventory().setItem(12, new ItemStack(Items.DIAMOND, 7));
			player().getInventory().setItem(13, new ItemStack(Items.EMERALD, 7));
		});
		context.waitTicks(5);
		press("key.grindworker.put_away");
		await("putting things away", 300);
		check("cobblestone and diamonds are in their chests", () -> server.computeOnServer(s -> count(chest, Items.COBBLESTONE) == 104 && count(barrel, Items.DIAMOND) == 8 && count(other, Items.WHEAT) == 1));
		check("the hotbar and what fits nowhere stay", () -> carried(Items.COBBLESTONE) == 64 && carried(Items.EMERALD) == 7 && carried(Items.DIAMOND) == 0);
	}

	private int count(BlockPos pos, Item item) {
		return ((Container) level().getBlockEntity(pos)).countItem(item);
	}

	private void putAwayFar() {
		fresh(0.5, 0.5, 0);
		BlockPos near = new BlockPos(-4, 101, 3);
		BlockPos far = new BlockPos(12, 101, -8);
		set(near, Blocks.BARREL);
		set(far, Blocks.BARREL);
		onServer(() -> {
			put(near, 0, new ItemStack(Items.IRON_INGOT, 1));
			put(far, 0, new ItemStack(Items.GOLD_INGOT, 1));
			player().getInventory().setItem(10, new ItemStack(Items.IRON_INGOT, 64));
			player().getInventory().setItem(11, new ItemStack(Items.GOLD_INGOT, 64));
		});
		context.waitTicks(5);
		start(() -> new PutAway(true));
		await("putting things away further off", 500);
		check("it walks to both", () -> server.computeOnServer(s -> count(near, Items.IRON_INGOT) == 65 && count(far, Items.GOLD_INGOT) == 65));
	}

	private void mend() {
		fresh(0.5, 0.5, 0);
		onServer(() -> {
			ItemStack pick = enchant(new ItemStack(Items.DIAMOND_PICKAXE), Enchantments.MENDING, 1);
			pick.setDamageValue(300);
			ItemStack helmet = enchant(new ItemStack(Items.DIAMOND_HELMET), Enchantments.MENDING, 1);
			helmet.setDamageValue(100);
			ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
			sword.setDamageValue(50);
			player().getInventory().setItem(14, pick);
			player().getInventory().setItem(15, sword);
			player().getInventory().setItem(0, new ItemStack(Items.STICK));
			player().getInventory().setItem(1, new ItemStack(Items.EXPERIENCE_BOTTLE, 64));
			player().getInventory().setItem(20, new ItemStack(Items.EXPERIENCE_BOTTLE, 64));
			player().setItemSlot(EquipmentSlot.HEAD, helmet);
			player().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
		});
		context.waitTicks(5);
		start(Mend::new);
		await("mending", 900);
		check("the pickaxe and the helmet are whole, the sword is not", () -> server.computeOnServer(s -> !player().getInventory().getItem(14).isDamaged() && player().getInventory().getItem(14).is(Items.DIAMOND_PICKAXE)
				&& !player().getItemBySlot(EquipmentSlot.HEAD).isDamaged() && player().getInventory().getItem(15).getDamageValue() == 50));
		check("the totem is back in the off hand", () -> server.computeOnServer(s -> player().getOffhandItem().is(Items.TOTEM_OF_UNDYING) && player().getMainHandItem().is(Items.STICK)));
		check("few bottles are wasted", () -> carried(Items.EXPERIENCE_BOTTLE) > 128 - 40);
	}

	private void fish() {
		fresh(0.5, -4.5, 0);
		command("fill -4 99 -3 4 99 6 minecraft:stone");
		command("fill -3 100 -2 3 100 5 minecraft:water");
		onServer(() -> {
			ItemStack rod = enchant(new ItemStack(Items.FISHING_ROD), Enchantments.LURE, 5);
			player().getInventory().setItem(3, rod);
		});
		command("tp @p 0.5 101 -4.5 0 25");
		context.waitTicks(10);
		start(() -> new Fish(2));
		await("fishing", 1500);
		check("two catches are in the bag", () -> carried(stack -> !stack.is(Items.FISHING_ROD)) >= 2 && result().contains("2 bites"));
		fresh(0.5, -4.5, 180);
		give(new ItemStack(Items.FISHING_ROD));
		start(() -> new Fish(0));
		await("fishing on land", 600);
		check("it says that there is no water", () -> result().contains("Look at the water"));
	}

	/** A list of jobs from the screen: to a waypoint, then to coordinates. */
	private void screen() {
		fresh(0.5, 0.5, 0);
		FabricLoader.getInstance().getObjectShare().put("sanadianhud:places", (Supplier<Map<String, BlockPos>>) () -> Map.of("Home base", new BlockPos(6, 101, 6)));
		openScreen("key.grindworker.menu");
		clickTab(7);
		context.takeScreenshot("screen-go-to");
		type("Place", "home base");
		clickButton("Do this later in a list");
		type("Place", "-8 101 6");
		clickButton("Do this later in a list");
		context.takeScreenshot("screen-list");
		clickButton("Start the list");
		check("the list starts", () -> isBusy() && screenName().isEmpty());
		eventually("the waypoint is first", 100, () -> isAt(6.5, 101, 6.5, 2.2));
		await("the list", 200);
		check("the coordinates are next", () -> isAt(-7.5, 101, 6.5, 2.2) && result().contains("you are at -8 101 6"));
		openScreen("key.grindworker.menu");
		type("Place", "nowhere at all");
		clickButton("Start");
		check("an unknown place does not start", () -> !isBusy() && !screenName().isEmpty());
		for (int tab = 0; tab < 9; tab++) {
			clickTab(tab);
			context.takeScreenshot("screen-" + tab);
		}
		press("key.grindworker.menu");
	}

	private void clickTab(int tab) {
		double[] corner = context.computeOnClient(client -> new double[] {(client.gui.screen().width - Math.min(client.gui.screen().width - 12, 420)) / 2, (client.gui.screen().height - Math.min(client.gui.screen().height - 12, 236)) / 2});
		clickAt(corner[0] + 40, corner[1] + 16 + tab * 24);
	}

	private void strictServer() {
		fresh(0.5, 0.5, 0);
		config(config -> config.servers.put("localhost", false));
		config(config -> config.servers.put("127.0.0.1", false));
		config(config -> config.servers.put("singleplayer", false));
		start(() -> new GoTo("the far end", new BlockPos(28, 101, 0)));
		check("it can be switched off for a server", () -> !isBusy());
		config(config -> config.servers.clear());
	}
}
