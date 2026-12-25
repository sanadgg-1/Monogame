package gsetrunner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import kittracker.Place;
import kittracker.Things;
import kittracker.Tracker;
import kittracker.plan.Gear;
import kittracker.plan.Keys;
import kittracker.plan.Thing;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;

/** What the player carries, and what lies in the chests that Kit Tracker remembers. */
final class Goods {
	/** Something to have in the bag. */
	record Want(String name, Predicate<ItemStack> item, int count) {}

	/** Chests further away than this are another base. */
	private static final double FAR = 96;

	private final Tracker tracker;
	/** The places of the run. Chests around any of them count. */
	private final List<BlockPos> centers;

	Goods(Tracker tracker, List<BlockPos> centers) {
		this.tracker = tracker;
		this.centers = centers;
	}

	/** What a plan calls this item, or an empty string when it is not for using up, such as worn gear or a full box. */
	static String key(ItemStack stack) {
		if (stack.isEmpty() || Things.inside(stack).findAny().isPresent()) return "";
		return switch (Things.of(stack)) {
			case Thing.Plain(String key) -> key;
			case Gear gear -> gear.isBook() ? Keys.book(gear.enchants()) : gear.enchants().isEmpty() && gear.penalty() == 0 ? gear.item() : "";
		};
	}

	/** This many of what a plan calls so. */
	Want want(String key, double count) {
		Set<String> members = Keys.isChoice(key) ? Set.copyOf(tracker.methods().members(key)) : Set.of(key);
		return new Want(Things.name(key, tracker.registries()), stack -> members.contains(key(stack)), (int) Math.ceil(count));
	}

	/** This piece of gear, just as it is. */
	Want want(Gear gear, int count) {
		return new Want(Things.name(gear.item(), tracker.registries()), stack -> Things.of(stack).equals(gear), count);
	}

	/** Named and custom items belong to somebody. Stick Trader leaves them alone too. */
	private static boolean isPlain(ItemStack stack) {
		return stack.getComponentsPatch().isEmpty();
	}

	static boolean isLog(ItemStack stack) {
		return stack.is(ItemTags.LOGS) && isPlain(stack);
	}

	static boolean isPlank(ItemStack stack) {
		return stack.is(ItemTags.PLANKS) && isPlain(stack);
	}

	static boolean isWood(ItemStack stack) {
		return isLog(stack) || isPlank(stack);
	}

	static boolean isSapling(ItemStack stack) {
		return stack.is(ItemTags.SAPLINGS) && isPlain(stack);
	}

	static boolean isStick(ItemStack stack) {
		return stack.is(Items.STICK) && isPlain(stack);
	}

	static int carriedSticks() {
		return count(bag(), Goods::isStick);
	}

	/** Slots in the bag with something like this in them. */
	int slots(Predicate<ItemStack> item) {
		return (int) free().stream().filter(stack -> !stack.isEmpty() && item.test(stack)).count();
	}

	private static List<ItemStack> bag() {
		Inventory bag = Minecraft.getInstance().player.getInventory();
		return bag.getNonEquipmentItems();
	}

	/** Without what the player keeps. */
	private List<ItemStack> free() {
		return bag().stream().filter(stack -> !tracker.isKept(stack)).toList();
	}

	int carried(Predicate<ItemStack> item) {
		return count(free(), item);
	}

	private static int count(List<ItemStack> stacks, Predicate<ItemStack> item) {
		return stacks.stream().filter(stack -> !stack.isEmpty() && item.test(stack)).mapToInt(ItemStack::getCount).sum();
	}

	/** Chests with this in them, nearest first. */
	List<BlockPos> chestsWith(Predicate<ItemStack> item) {
		return chests().stream().filter(place -> count(place.items(), item) > 0).map(place -> place.pos).toList();
	}

	/** Only in chests like these. */
	int stored(Predicate<ItemStack> item, Predicate<BlockPos> where) {
		return chests().stream().filter(place -> where.test(place.pos)).mapToInt(place -> count(place.items(), item)).sum();
	}

	int stored(Predicate<ItemStack> item) {
		return chests().stream().mapToInt(place -> count(place.items(), item)).sum();
	}

	private List<Place> chests() {
		List<Place> found = new ArrayList<>(tracker.storage().places().stream().filter(place -> place.counted && reaches(place)).toList());
		found.sort(Comparator.comparingDouble(place -> place.pos.distToCenterSqr(Minecraft.getInstance().player.position())));
		return found;
	}

	/** Whether the player can go there and take something out. The plan counts on nothing else. */
	boolean reaches(Place place) {
		return !place.notFound && place.dimension.equals(Minecraft.getInstance().level.dimension().identifier().toString()) && isChest(Block.byItem(place.block)) && isNear(place.pos);
	}

	/** Chests with this in them that nobody has opened since then, nearest first. */
	List<BlockPos> notSeenSince(long time, Predicate<ItemStack> item) {
		return chests().stream().filter(place -> place.seen < time && count(place.items(), item) > 0).map(place -> place.pos).toList();
	}

	/** Whether Kit Tracker knows what is in there. */
	boolean isKnown(BlockPos chest) {
		return known(chest) != null;
	}

	private Place known(BlockPos chest) {
		return chests().stream().filter(place -> place.pos.equals(chest)).findFirst().orElse(null);
	}

	/** Whether nothing more fits in there, as far as is known. */
	boolean isFull(BlockPos chest) {
		Place place = known(chest);
		return place != null && place.items().size() >= place.size && place.items().stream().allMatch(stack -> stack.getCount() >= stack.getMaxStackSize());
	}

	/** Whether there was something like this in it. */
	boolean isIn(BlockPos chest, Predicate<ItemStack> item) {
		Place place = known(chest);
		return place != null && count(place.items(), item) > 0;
	}

	private boolean isNear(BlockPos pos) {
		return centers.stream().anyMatch(center -> center.closerThan(pos, FAR));
	}

	private static boolean isChest(Block block) {
		return block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof ShulkerBoxBlock;
	}
}
