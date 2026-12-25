package gsetrunner;

import grindworker.Job;
import java.util.List;
import java.util.UUID;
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

	/** Opens a villager without buying or selling. */
	public static Job visit(UUID id, BlockPos pos) {
		return new Visit(id, pos, "the test villager", "opens the test villager", 0);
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

	/** Whether the player has to click the villagers. */
	public static void indexByHand(boolean on) {
		GsetRunner.config().indexByHand = on;
	}

	/** Such as "2 of 5" while the player clicks the villagers, or null. */
	public static String indexed() {
		return GsetRunner.handIndex() == null ? null : GsetRunner.handIndex().known() + " of " + GsetRunner.handIndex().all();
	}

	public static BlockPos placeOf(Spot spot) {
		Config.Place place = GsetRunner.places().get(spot);
		return place == null ? null : place.pos();
	}

	public static boolean isActive() {
		return GsetRunner.isActive();
	}

	/** Such as "Wood", or "" while nothing runs. */
	public static String stage() {
		return GsetRunner.run() == null ? "" : GsetRunner.run().stage();
	}

	/** Emeralds needed, emeralds there, what the wood brings, and logs to chop. Null as long as nobody knows. */
	public static int[] sums() {
		Sums sums = GsetRunner.run() == null ? null : GsetRunner.run().sums();
		return sums == null ? null : new int[] {sums.needed(), sums.have(), sums.wood(), sums.logs()};
	}

	/** How many kits an hour it says. */
	public static double perHour() {
		return GsetRunner.run() == null || GsetRunner.run().pace() == null ? 0 : GsetRunner.run().pace().kitsPerHour();
	}

	public static double secondsLeft() {
		return GsetRunner.run() == null || GsetRunner.run().pace() == null ? -1 : GsetRunner.run().pace().secondsLeft();
	}

	/** Emeralds from glass panes so far, and rounds. */
	public static int[] panes() {
		return GsetRunner.run() == null ? null : new int[] {GsetRunner.run().panes().made(), GsetRunner.run().panes().rounds()};
	}

	/** The newest log as text, or an empty one. */
	public static String log() {
		String text = Journal.text();
		return text == null ? "" : text;
	}

	public static List<String> needsYou() {
		return GsetRunner.needsYou();
	}
}
