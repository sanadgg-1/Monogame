package gsetrunner;

import grindworker.Job;
import java.util.List;
import kittracker.KitTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;

/** Lets tests do one part of a run on its own. */
public final class PartHelp {
	private PartHelp() {}

	private static Goods goods() {
		return new Goods(KitTracker.tracker(), List.of(new BlockPos(0, 101, 0)));
	}

	public static Job fetch(String key, int count) {
		Goods goods = goods();
		return new Fetch(goods, List.of(goods.want(key, count)), 4);
	}

	public static Job store(BlockPos chest, ItemStack like) {
		return new Store(chest, "the test chest", stack -> stack.is(like.getItem()));
	}

	public static Job shelves(int count) {
		return new Shelves(count);
	}

	public static Job anvil(BlockPos pos) {
		return new PutBlock(List.of(pos), "anvil", stack -> stack.is(ItemTags.ANVIL), state -> state.is(BlockTags.ANVIL));
	}

	public static Job farm(BlockPos pos, float yaw, float pitch, int level) {
		return new XpFarm(new Config.Place(pos.getX(), pos.getY(), pos.getZ(), yaw, pitch), level);
	}

	public static void place(Spot spot, BlockPos pos, float yaw, float pitch) {
		GsetRunner.places().put(spot, new Config.Place(pos.getX(), pos.getY(), pos.getZ(), yaw, pitch));
	}

	public static void place(Spot spot, BlockPos pos) {
		place(spot, pos, 0, 0);
	}

	public static void forgetPlaces() {
		GsetRunner.places().clear();
	}

	public static List<String> needsYou() {
		return GsetRunner.needsYou();
	}
}
