package gsetrunner.test;

import grindworker.GrindWorker;
import gsetrunner.Config;
import gsetrunner.GsetRunner;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import kittracker.KitTracker;
import kittracker.Things;
import kittracker.Tracker;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import testtools.ClientTest;

/** A small base with everything a run needs. */
@SuppressWarnings("UnstableApiUsage")
abstract class RunTest extends ClientTest {
	static final BlockPos MIDDLE = new BlockPos(0, 101, 0);
	static final AABB AREA = new AABB(-32, 95, -32, 32, 160, 32);

	/** Set while the server fells whole trees at once. */
	boolean fells;
	/** Logs that the player cut. */
	volatile int cut;

	static Tracker tracker() {
		return KitTracker.tracker();
	}

	/** An empty platform, and the player in the middle of it. */
	void fresh() {
		context.runOnClient(client -> {
			GrindWorker.worker().stop(null);
			// The built-in path finder has to be chosen.
			GsetRunner.config().macro = Config.Macro.BOTH;
			GsetRunner.config().panes = false;
			GrindWorker.config().baritone = FabricLoader.getInstance().isModLoaded("baritone");
			List.copyOf(tracker().traders().all()).forEach(tracker().traders()::forget);
			List.copyOf(tracker().storage().places()).forEach(tracker().storage()::forget);
		});
		for (int y = 101; y < 150; y += 10) command("fill -28 " + y + " -28 28 " + (y + 9) + " 28 minecraft:air");
		command("fill -28 100 -28 28 100 28 minecraft:smooth_quartz");
		command("kill @e[type=!minecraft:player]");
		onServer(() -> {
			player().getInventory().clearContent();
			player().setHealth(20);
			player().getFoodData().setFoodLevel(20);
			player().setExperienceLevels(0);
			player().setExperiencePoints(0);
		});
		command("tp @p 0.5 101 0.5 0 0");
		// Villagers restock during their working hours.
		command("time set 3000");
		context.waitTicks(20);
	}

	/** Call once, for a server that fells whole trees while {@link #fells} is set. */
	void plugin() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (!fells || !state.is(BlockTags.LOGS)) return;
			cut++;
			fell(level, pos);
		});
	}

	private static void fell(Level level, BlockPos from) {
		Deque<BlockPos> open = new ArrayDeque<>(List.of(from));
		Set<BlockPos> seen = new HashSet<>(open);
		while (!open.isEmpty()) {
			BlockPos log = open.remove();
			for (BlockPos pos : BlockPos.betweenClosed(log.offset(-1, -1, -1), log.offset(1, 1, 1))) {
				if (!level.getBlockState(pos).is(BlockTags.LOGS) || !seen.add(pos.immutable())) continue;
				open.add(pos.immutable());
				Block.dropResources(level.getBlockState(pos), level, pos);
				level.removeBlock(pos, false);
			}
		}
	}

	void set(BlockPos pos, Block block) {
		set(pos, block.defaultBlockState());
	}

	void set(BlockPos pos, BlockState state) {
		onServer(() -> level().setBlockAndUpdate(pos, state));
	}

	void kit(int wanted, ItemStack... stacks) {
		context.runOnClient(client -> {
			tracker().kit().lines.clear();
			for (ItemStack stack : stacks) tracker().kit().add(stack, stack.getCount());
			tracker().kit().wanted = wanted;
			tracker().changed();
			tracker().refresh();
		});
	}

	/** Fills a chest, and opens it once so that it is known. */
	void chest(BlockPos pos, Block block, boolean open, ItemStack... stacks) {
		set(pos, block);
		onServer(() -> IntStream.range(0, stacks.length).forEach(i -> put(pos, i, stacks[i].copy())));
		context.waitTicks(3);
		if (open) open(pos);
	}

	int inChest(BlockPos pos, Predicate<ItemStack> item) {
		return server.computeOnServer(s -> {
			int count = 0;
			BaseContainerBlockEntity chest = (BaseContainerBlockEntity) level().getBlockEntity(pos);
			for (int i = 0; i < chest.getContainerSize(); i++) if (item.test(chest.getItem(i))) count += chest.getItem(i).getCount();
			return count;
		});
	}

	static boolean isLike(ItemStack stack, ItemStack want) {
		return stack.is(want.getItem()) && Things.enchants(stack).equals(Things.enchants(want));
	}

	ItemStack helmet() {
		return enchant(enchant(new ItemStack(Items.DIAMOND_HELMET), Enchantments.PROTECTION, 4), Enchantments.UNBREAKING, 3);
	}

	/** Silverfish bite. */
	void wearArmor() {
		command("item replace entity @p armor.head with minecraft:iron_helmet");
		command("item replace entity @p armor.chest with minecraft:diamond_chestplate");
		command("item replace entity @p armor.legs with minecraft:diamond_leggings");
		command("item replace entity @p armor.feet with minecraft:iron_boots");
	}

	void tree(String feature, int x, int z) {
		command("fill " + (x - 2) + " 100 " + (z - 2) + " " + (x + 2) + " 100 " + (z + 2) + " minecraft:dirt");
		command("place feature minecraft:" + feature + " " + x + " 101 " + z);
	}

	/** Big spruces without a gap between them, on a rectangle of podzol in the sand. */
	void patch(int x, int z, int width, int depth) {
		command("fill " + (x - 4) + " 99 " + (z - 4) + " " + (x + 2 * width + 3) + " 99 " + (z + 2 * depth + 3) + " minecraft:stone");
		command("fill " + (x - 4) + " 100 " + (z - 4) + " " + (x + 2 * width + 3) + " 100 " + (z + 2 * depth + 3) + " minecraft:sand");
		command("fill " + x + " 100 " + z + " " + (x + 2 * width - 1) + " 100 " + (z + 2 * depth - 1) + " minecraft:podzol");
		for (int i = 0; i < width * depth; i++) {
			BlockPos corner = new BlockPos(x + i % width * 2, 101, z + i / width * 2);
			for (int tries = 0; tries < 9 && !server.computeOnServer(s -> level().getBlockState(corner).is(BlockTags.LOGS)); tries++) command("place feature minecraft:mega_spruce " + corner.getX() + " 101 " + corner.getZ());
		}
	}

	/** One block wide and two high, with the workstation in the opening and the head above it. */
	Villager cell(boolean left, int floor, int z, ResourceKey<VillagerProfession> profession, Block station, MerchantOffer... trades) {
		int x = left ? -2 : 3;
		int front = left ? -1 : 2;
		command("fill " + x + " " + floor + " " + z + " " + x + " " + (floor + 1) + " " + z + " minecraft:air");
		command("setblock " + front + " " + (floor + 1) + " " + z + " minecraft:air");
		set(new BlockPos(front, floor, z), station);
		Villager villager = villager(x + 0.5, z + 0.5, profession, 5, trades);
		onServer(() -> {
			villager.setPos(x + 0.5, floor, z + 0.5);
			villager.setNoAi(false);
			// Otherwise it does not know that it has a job, and never restocks.
			villager.refreshBrain(level());
		});
		return villager;
	}

	int dropped(Predicate<ItemStack> item) {
		return server.computeOnServer(s -> level().getEntitiesOfClass(ItemEntity.class, AREA, any -> item.test(any.getItem())).stream().mapToInt(any -> any.getItem().getCount()).sum());
	}

	boolean isBusy() {
		return context.computeOnClient(client -> GrindWorker.worker().isBusy());
	}

	String result() {
		return context.computeOnClient(client -> GrindWorker.worker().lastResult());
	}

	String status() {
		return context.computeOnClient(client -> GrindWorker.worker().status());
	}

	void startRun() {
		String problem = context.computeOnClient(client -> GsetRunner.start());
		if (problem != null) System.out.println("RESULT state could not start: " + problem);
	}

	/** Waits until the work is over, and does something every tick meanwhile. */
	void await(String test, int ticks, Runnable meanwhile) {
		long begin = System.nanoTime();
		int used = 0;
		String last = "";
		while (isBusy() && used < ticks) {
			context.waitTick();
			meanwhile.run();
			used++;
			if (used % 40 == 0) {
				String now = status();
				if (!now.equals(last)) System.out.println("RESULT log " + used + " " + now);
				last = now;
			}
			if (used % 1200 == 0) context.takeScreenshot("at-" + used);
		}
		boolean over = !isBusy();
		System.out.println("RESULT timing " + test + ": " + used + " ticks, " + (System.nanoTime() - begin) / 1_000_000_000 + " s, " + result());
		check(test + " is over", () -> over);
		context.runOnClient(client -> GrindWorker.worker().stop(null));
		context.waitTicks(5);
	}

	void await(String test, int ticks) {
		await(test, ticks, () -> {});
	}

	@Override
	protected void beforeCheck(Minecraft client) {
		if (tracker().storage() != null) tracker().refresh();
	}

	@Override
	protected String describeState() {
		String client = context.computeOnClient(c -> "screen " + c.gui.screen() + ", plan " + tracker().plan().steps().stream().map(step -> step.output() + " x" + step.missing()).toList() + " jobs " + tracker().plan().jobs().size());
		return server.computeOnServer(s -> player().getInventory().getNonEquipmentItems().stream().filter(stack -> !stack.isEmpty()).map(stack -> stack + (Things.enchants(stack).isEmpty() ? "" : Things.enchants(stack).toString())).toList() + ", level " + player().experienceLevel) + " at " + server.computeOnServer(s -> player().position()) + ", dropped " + server.computeOnServer(s -> level().getEntitiesOfClass(ItemEntity.class, AREA, any -> true).stream().map(any -> any.getItem() + " at " + any.position()).toList()) + " " + client;
	}
}
