package grindbrain.link;

import grindbrain.words.Order.Task;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;

/** What Grind Brain needs from Grind Worker. */
public interface Jobs {
	/** @param block a chest to stand in front of, not a spot to stand on */
	record Target(String label, BlockPos pos, boolean block) {}

	/** The same job with the numbers that are set in Grind Worker where the player named none. */
	Task filled(Task task);

	/**
	 * Starts these jobs in place of what it does now.
	 *
	 * @param places where a name is. It is only asked for names that were found before
	 * @param here where "come back" leads
	 * @return why it can't, or null
	 */
	String start(List<Task> tasks, Function<String, Target> places, BlockPos here);

	boolean isBusy();

	/** What it does now, or empty. */
	String status();

	/** How the last job ended, or empty. */
	String lastResult();

	void stop();
}
