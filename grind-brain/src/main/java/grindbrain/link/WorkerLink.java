package grindbrain.link;

import grindbrain.words.Order.Task;
import grindworker.Build;
import grindworker.Farm;
import grindworker.Fish;
import grindworker.GoTo;
import grindworker.GrindWorker;
import grindworker.Job;
import grindworker.Lumberjack;
import grindworker.Mend;
import grindworker.PutAway;
import grindworker.Tunnel;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;

/** The real Grind Worker. Only loaded when that mod is there. */
final class WorkerLink implements Jobs {
	@Override
	public Task filled(Task task) {
		return switch (task) {
			case Task.Tunnel(int blocks) when blocks == 0 -> new Task.Tunnel(GrindWorker.config().tunnelLength);
			case Task.Trees(int trees) when trees == 0 -> new Task.Trees(GrindWorker.config().trees);
			default -> task;
		};
	}

	@Override
	public String start(List<Task> tasks, Function<String, Target> places, BlockPos here) {
		return GrindWorker.worker().start(tasks.stream().map(task -> job(task, places, here)).toList());
	}

	private static Job job(Task task, Function<String, Target> places, BlockPos here) {
		return switch (task) {
			case Task.Tunnel(int blocks) -> new Tunnel(blocks);
			case Task.Trees(int trees) -> new Lumberjack(trees);
			case Task.Farm(boolean keepsGoing) -> new Farm(keepsGoing);
			case Task.Fish(int bites) -> new Fish(bites);
			case Task.Mend() -> new Mend();
			case Task.Build() -> new Build();
			case Task.PutAway() -> new PutAway(true);
			case Task.Back() -> new GoTo("where you started", here);
			case Task.GoToSpot(int x, Integer y, int z) when y == null -> GoTo.surface(x + " " + z, x, z);
			case Task.GoToSpot(int x, Integer y, int z) -> new GoTo(x + " " + y + " " + z, new BlockPos(x, y, z));
			case Task.GoTo(String place) -> {
				Target target = places.apply(place);
				yield target.block() ? GoTo.reach(target.label(), target.pos()) : new GoTo(target.label(), target.pos());
			}
		};
	}

	@Override
	public boolean isBusy() {
		return GrindWorker.worker().isBusy();
	}

	@Override
	public String status() {
		return GrindWorker.worker().status();
	}

	@Override
	public String lastResult() {
		return GrindWorker.worker().lastResult();
	}

	@Override
	public void stop() {
		GrindWorker.worker().stop("");
	}
}
