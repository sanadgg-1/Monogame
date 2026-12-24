package grindworker.test;

import grindworker.Config;
import grindworker.GrindWorker;
import grindworker.Job;
import grindworker.Worker;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import testtools.ClientTest;

/** Starts jobs and looks at what they made of the world. */
@SuppressWarnings("UnstableApiUsage")
abstract class WorkerTest extends ClientTest {
	/** Set to a number of ticks to see what the job thinks that often. */
	private static final String TRACE = System.getenv("TRACE");
	/** Everything the tests build stands above this. */
	static final AABB AREA = new AABB(-13, 95, -13, 31, 160, 13);

	/** An empty platform, and the player on it. */
	protected void fresh(double x, double z, float yaw) {
		context.runOnClient(client -> GrindWorker.worker().stop(null));
		command("fill -14 101 -14 32 120 14 minecraft:air");
		command("fill -14 121 -14 32 140 14 minecraft:air");
		command("fill -12 100 -12 30 100 12 minecraft:stone");
		command("kill @e[type=!minecraft:player]");
		onServer(() -> {
			player().getInventory().clearContent();
			player().setHealth(20);
			player().getFoodData().setFoodLevel(20);
		});
		command("tp @p " + x + " 101 " + z + " " + yaw + " 0");
		context.waitTicks(15);
	}

	protected void set(BlockPos pos, Block block) {
		set(pos, block.defaultBlockState());
	}

	protected void set(BlockPos pos, BlockState state) {
		onServer(() -> level().setBlock(pos, state, 18));
	}

	protected boolean isBlock(BlockPos pos, Block block) {
		return server.computeOnServer(s -> level().getBlockState(pos).is(block));
	}

	protected void config(Consumer<Config> change) {
		context.runOnClient(client -> change.accept(GrindWorker.config()));
	}

	protected void start(Supplier<Job> job) {
		String problem = context.computeOnClient(client -> GrindWorker.worker().start(List.of(job.get())));
		if (problem != null) System.out.println("RESULT state could not start: " + problem);
	}

	protected boolean isBusy() {
		return context.computeOnClient(client -> GrindWorker.worker().isBusy());
	}

	protected String result() {
		return context.computeOnClient(client -> GrindWorker.worker().lastResult());
	}

	/** What the job has in mind right now. */
	private static String trace(LocalPlayer player) {
		StringBuilder all = new StringBuilder(GrindWorker.worker().status()).append(" at ").append(player.position()).append(' ').append(Math.round(player.getYRot())).append(' ').append(Math.round(player.getXRot()));
		try {
			Field current = Worker.class.getDeclaredField("job");
			current.setAccessible(true);
			Object job = current.get(GrindWorker.worker());
			if (job == null) return all.toString();
			for (Field field : job.getClass().getDeclaredFields()) {
				if (Modifier.isStatic(field.getModifiers()) || field.getName().equals("plan")) continue;
				field.setAccessible(true);
				String value = String.valueOf(field.get(job)).replace("BlockPos", "");
				all.append(", ").append(field.getName()).append(' ').append(value.length() > 160 ? value.substring(0, 160) + "..." : value);
			}
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		return all.toString();
	}

	/** Waits until every job is over. */
	protected void await(String test, int ticks) {
		long begin = System.nanoTime();
		int used = 0;
		while (isBusy() && used < ticks) {
			context.waitTick();
			used++;
			if (TRACE != null && used % Integer.parseInt(TRACE) == 0) System.out.println("RESULT trace " + used + " " + context.computeOnClient(client -> trace(client.player)));
		}
		boolean over = !isBusy();
		String status = context.computeOnClient(client -> GrindWorker.worker().status());
		System.out.println("RESULT timing " + test + ": " + used + " ticks, " + (System.nanoTime() - begin) / 1_000_000_000 + " s, " + result());
		check(test + " is over", () -> over);
		if (!over) System.out.println("RESULT state still " + status);
		context.runOnClient(client -> GrindWorker.worker().stop(null));
		context.waitTicks(5);
	}

	/** Items on the ground. Call on the server. */
	protected int dropped() {
		return level().getEntitiesOfClass(ItemEntity.class, AREA).stream().mapToInt(item -> item.getItem().getCount()).sum();
	}

	/** Blocks of a kind in a box. */
	protected int blocks(BlockPos from, BlockPos to, Block block) {
		return server.computeOnServer(s -> {
			int count = 0;
			for (BlockPos pos : BlockPos.betweenClosed(from, to)) if (level().getBlockState(pos).is(block)) count++;
			return count;
		});
	}

	@Override
	protected String describeState() {
		Worker worker = context.computeOnClient(client -> GrindWorker.worker());
		String now = context.computeOnClient(client -> worker.status() + " | " + worker.lastResult());
		return now + " | " + server.computeOnServer(s -> player().position() + " looks " + player().getYRot() + " " + player().getXRot() + ", health " + player().getHealth() + ", food " + player().getFoodData().getFoodLevel() + ", "
				+ IntStream.range(0, player().getInventory().getContainerSize()).mapToObj(player().getInventory()::getItem).filter(stack -> !stack.isEmpty()).map(ItemStack::toString).collect(Collectors.joining(", ")) + ", dropped " + dropped() + level().getEntitiesOfClass(ItemEntity.class, AREA).stream().limit(12).map(item -> " " + item.getItem() + " " + item.blockPosition().toShortString()).toList());
	}
}
