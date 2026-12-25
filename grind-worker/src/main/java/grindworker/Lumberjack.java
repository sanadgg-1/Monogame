package grindworker;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Fells whole trees, also big spruces: climbs inside the trunk on its own logs and digs itself down again.
 * On servers with a plugin for that it only cuts the lowest log and collects the rest.
 */
public final class Lumberjack extends Job {
	private static final int HEIGHT = 8;
	private static final int BIGGEST_TREE = 600;
	/** Houses have logs too, but not with leaves that would wither. */
	private static final int FEWEST_LEAVES = 4;
	private static final int REPLANT_TICKS = 180;
	/** Read by Auto Replant: no saplings until this {@link System#nanoTime()}. */
	private static final String HOLD = "autoreplant:hold_until";
	/** Longer than a meal, during which the job stands still. */
	private static final long HOLD_NANOS = 10_000_000_000L;
	private static final int MOST_PLANTING_PLACES = 3;
	private static final int HIGHEST = 48;
	/** Things up to here are picked up from the ground. */
	private static final int LOW = 2;
	private static final int COLLECT_RANGE = 9;
	/** So far it goes back for logs between two trees. The rest comes last. */
	private static final double ON_THE_WAY = 14;
	/** Things on the ground vanish after five minutes. */
	private static final long ITEMS_LAST_NANOS = 300_000_000_000L;
	/** Logs this far above the feet can be cut without climbing. */
	private static final int EASY_REACH = 4;
	private static final int MOST_DESCENTS = 3;
	private static final int MOST_SLIPS = 4;
	private static final int SLIP_TICKS = 20;
	/** After so long without a log cut or picked up it leaves the rest of the tree. */
	private static final int IDLE_TICKS = 20 * 60;
	/** How long a plugin may take to begin with the rest of the tree, and to go on with it. */
	private static final int REACT_TICKS = 40;
	/** How often it looks at the other trees. */
	private static final int WATCH_TICKS = 4;
	/** Nobody cuts logs faster than this. */
	private static final int CUT_TICKS = 6;
	/** With so many logs gone that were not cut here the server fells trees. */
	private static final int MOST_TAKEN = 6;
	/** How long the logs it drops may take to show up. */
	private static final int SHOW_UP_TICKS = 40;
	/** After so many trees in a row that stayed as they were there is no such plugin. */
	private static final int MOST_STANDING = 2;

	private static final int MOST_MENDS = 3;
	/** So many trees mean all that are there. */
	public static final int ALL = 1000;

	private enum Phase { FIND, CUT, DOWN, PLANT, COLLECT, REPLANT }

	private final int wanted;
	private final BooleanSupplier enough;
	private Phase phase = Phase.FIND;
	private BlockPos start;
	/** How far below the start the ground is. */
	private int lowest;
	private int felled;
	/** Of the trees before this one. */
	private int logs;
	private boolean usesAxe;
	/** The wood of this tree, or of the last one. */
	private Block kind = Blocks.SPRUCE_LOG;
	private final List<BlockPos> base = new ArrayList<>();

	/** One tree of a patch in which the trunks touch each other. @param size how many logs it had */
	private record Tree(ResourceKey<Level> where, Block kind, List<BlockPos> spots, int size, long at) {}

	/** Trees that are gone, and that wait for enough saplings. The leaves drop more of them later. */
	private static final List<Tree> BARE = new ArrayList<>();
	private static final long BARE_NANOS = 1_800_000_000_000L;
	/** All trees of the patches it worked in, because a server may take down more than the one that was cut. */
	private final List<Tree> patches = new ArrayList<>();
	/** A tree without its lowest logs that was left hanging, and whether it was the server that felled it. */
	private record Hanging(Tree tree, boolean reacted) {}

	/** What the next job goes on with, because the bag was full for example. Nothing grows there before it is gone. */
	private static final List<Hanging> HANGING = new ArrayList<>();
	/** The spots of every tree in the patch of this tree, only this one if it stands alone. */
	private List<List<BlockPos>> patch = List.of();
	/** The rectangles of podzol that it works on. */
	private final Set<Field> fields = new HashSet<>();
	/** Whether it plants everything before it collects the logs, so that the new trees grow meanwhile. */
	private boolean plantsFirst;
	/** The tree to collect the logs of. */
	private List<BlockPos> stump = List.of();
	/** Which columns belong to other trees than this one. */
	private final Map<BlockPos, Boolean> columns = new HashMap<>();

	/** Where a tree was, a little above the ground, and when it was felled. */
	private record Stump(ResourceKey<Level> where, BlockPos pos, long at) {}

	/** Logs on the leaves come down minutes later, maybe only after this job. */
	private static final List<Stump> STUMPS = new ArrayList<>();
	private final Set<BlockPos> left = new HashSet<>();
	private final Set<BlockPos> given = new HashSet<>();
	private final Set<BlockPos> done = new HashSet<>();
	/** How often it went back to a tree to plant it again. */
	private final Map<BlockPos, Integer> mended = new HashMap<>();
	/** Spots that could not be planted from here, and where that was tried from. */
	private final Set<BlockPos> unplanted = new HashSet<>();
	private final Set<BlockPos> triedFrom = new HashSet<>();
	private BlockPos cutting;
	/** A log on the ground that low leaves keep the player from, and those that were freed already. */
	private ItemEntity buried;
	private BlockPos buriedAt;
	private final Set<Freed> freed = new HashSet<>();

	/** One that fell onto the next leaves is worth another try. */
	private record Freed(int id, BlockPos pos) {}

	private Goal leafGoal;
	private Pickup pickup;
	private Goal goal;
	/** Where the player began to climb, or null on the ground. */
	private BlockPos ground;
	/** Picks up logs to climb on. Nothing new lies there until the next log is cut. */
	private boolean gathering;
	private boolean gathered;
	/** Whether it only climbs down for more logs, and how often it did without cutting anything in between. */
	private boolean again;
	private int descents;
	/** Climbing steps in a row that failed, and when to try again. */
	private int slips;
	/** The same on the way down. */
	private int stumbles;
	private long climbAt;
	/** What it had and what was left when it last got further, and for how long it has not. */
	private int lastLeft;
	private int lastHeld;
	private int idle;
	/** How many logs this tree had. */
	private int all;
	private int ticks;

	/** Whether this tree is cut log by log. */
	private boolean byHand;
	/** Whether leaves are in the way to the log, and whether it has cut some of them. */
	private boolean overgrown;
	private boolean opened;
	/** Logs that went without being cut here, less with time. */
	private int taken;
	/** Whether the server left something of it that is out of reach from the ground. */
	private boolean climbs;
	/** How much of the patch was left when it cut a log for the plugin, or 0 while it does not wait for the plugin. */
	private int before;
	private int waited;
	/** Whether more than the one log went since then. */
	private boolean fell;
	/** Trees in a row that the server left standing. */
	private int standing;
	/** Whether the server took logs by itself. Then nobody should stand on logs, because it takes those too. */
	private boolean reacted;
	/** What stood of the other trees when it last looked, or -1 if that was before it took on this one. */
	private int others = -1;
	/** Ticks since this job began. */
	private int age;
	/** Until when the server probably goes on with the other trees. */
	private int fallsUntil;
	/** Logs that nobody gets to without something to climb on. */
	private int tooHigh;
	/** The logs the player has once everything from this tree is collected. */
	private int due;

	/** @param wanted how many trees */
	public Lumberjack(int wanted) {
		this(wanted, () -> false);
	}

	/** @param enough stops after the tree with which this becomes true */
	public Lumberjack(int wanted, BooleanSupplier enough) {
		this.wanted = wanted;
		this.enough = enough;
	}

	@Override
	public String name() {
		return "Lumberjack";
	}

	/** How trees are cut, for the menus. */
	public static String mode(Config config) {
		return config.treePlugin ? "Plugin, 1 log" : "Vanilla, every log";
	}

	@Override
	public String progress() {
		return (wanted >= ALL ? count(felled, "tree", "trees") : felled + " of " + count(Math.max(wanted, felled), "tree", "trees")) + ", " + count(logs + all - left.size(), "log", "logs") + (standing >= MOST_STANDING ? ", no tree plugin here" : "")
				+ (tooHigh > 0 ? ", " + count(tooHigh, "log hangs", "logs hang") + " too high, bring some dirt to climb on" : "");
	}

	@Override
	protected boolean canPause() {
		return !tower.isBusy();
	}

	@Override
	protected String begin() {
		start = feet();
		// It may start up in a tree.
		lowest = 0;
		while (lowest < HIGHEST && !state(start.below(lowest + 1)).is(BlockTags.SUPPORTS_VEGETATION)) lowest++;
		if (lowest == HIGHEST) lowest = 0;
		usesAxe = hands.has(stack -> stack.is(ItemTags.AXES));
		pickup = new Pickup(walker, hands);
		for (Hanging hanging : List.copyOf(HANGING)) {
			if (!isHere(hanging.tree())) continue;
			HANGING.remove(hanging);
			if (!isHanging(hanging.tree())) continue;
			patches.add(hanging.tree());
			reacted |= hanging.reacted();
		}
		// Nothing may have grown there yet.
		Field field = Field.near(client.level, start.below(lowest), config.treeRange);
		if (field != null) {
			use(field, Blocks.SPRUCE_LOG);
			findBroken();
		}
		return find() || !stumps(config.treeRange + COLLECT_RANGE).isEmpty() || plantable() != null ? null : "there is no tree within " + config.treeRange + " blocks";
	}

	private boolean isAxeWorn() {
		return usesAxe && hands.toolFor(kind.defaultBlockState()) < 0;
	}

	@Override
	protected void tick() {
		// It plants by itself.
		hold(HOLD_NANOS);
		if (Pulse.isStalled() && !tower.isBusy()) {
			// Nothing can fall, drop or be cut as long as the server hangs, so all of the waiting starts anew after it.
			waited = 0;
			if (isStillFalling()) fallsUntil = age + REACT_TICKS;
			return;
		}
		age++;
		watchOthers();
		switch (phase) {
			case FIND -> {
				noticeFelled();
				boolean finished = felled >= wanted || enough.getAsBoolean();
				boolean full = hands.freeSlots() == 0;
				if (!full && sweep(ON_THE_WAY) || plantMore() || isStillFalling()) return;
				if (!finished && !full && !isAxeWorn() && find()) return;
				if (!full && sweep(config.treeRange + COLLECT_RANGE) || plantMore()) return;
				if (finished) done(progress());
				else if (full) done(progress() + ", your bag is full");
				else if (isAxeWorn()) done(progress() + ", no axe is left that is not about to break");
				else done(progress() + ", there are no more trees within " + config.treeRange + " blocks");
			}
			case CUT -> cut();
			case DOWN -> down();
			case PLANT -> {
				if (plantMore()) return;
				plantsFirst = false;
				base.clear();
				base.addAll(stump);
				phase = Phase.COLLECT;
				waited = 0;
				pickup.expect();
			}
			case COLLECT -> {
				if (hands.freeSlots() == 0 || !gather(base.getFirst().above(LOW), this::isWorthTheWay) && !shakeDown() && !isMoreToCome()) {
					beginPlanting();
				}
			}
			case REPLANT -> replant();
		}
	}

	@Override
	protected void end() {
		hold(0);
		if (client.level != null) patches.stream().filter(tree -> isHere(tree) && isHanging(tree)).forEach(tree -> HANGING.add(new Hanging(tree, reacted)));
	}

	private static void hold(long nanos) {
		FabricLoader.getInstance().getObjectShare().put(HOLD, System.nanoTime() + nanos);
	}

	/** Whether a plugin may still drop some of the logs. It can also put them into the bag. */
	private boolean isMoreToCome() {
		return !byHand && hands.count(stack -> stack.is(ItemTags.LOGS)) < due && ++waited <= SHOW_UP_TICKS;
	}

	/** Logs that lie on the ground where a tree was. */
	private List<ItemEntity> fallen(BlockPos around) {
		return lying(around, stack -> stack.is(ItemTags.LOGS));
	}

	private List<ItemEntity> lying(BlockPos around, Predicate<ItemStack> what) {
		return client.level.getEntitiesOfClass(ItemEntity.class, new AABB(around).inflate(COLLECT_RANGE, LOW + 1, COLLECT_RANGE), item -> item.isAlive() && item.onGround() && what.test(item.getItem()));
	}

	/** Logs, and saplings as long as there are too few for what is still bare. */
	private boolean isWanted(ItemStack stack) {
		if (stack.is(ItemTags.LOGS)) return true;
		if (!stack.is(ItemTags.SAPLINGS)) return false;
		int needed = BARE.stream().filter(tree -> stack.is(sapling(tree.kind()))).mapToInt(tree -> tree.spots().size()).sum();
		return needed > hands.count(held -> held.is(stack.getItem()));
	}

	/** The stumps not further away than this that still have logs, the nearest first. */
	private List<BlockPos> stumps(double range) {
		STUMPS.removeIf(stump -> System.nanoTime() - stump.at() > ITEMS_LAST_NANOS);
		return STUMPS.stream().filter(stump -> stump.where() == client.level.dimension()).map(Stump::pos).filter(pos -> pos.closerToCenterThan(player().position(), range) && !lying(pos, this::isWanted).isEmpty())
				.sorted(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player().position()))).toList();
	}

	/** Has another look where the trees were, for logs that came down from the leaves later on. @return whether it is still at it */
	private boolean sweep(double range) {
		for (BlockPos stump : stumps(range)) {
			if (gather(stump, item -> isWanted(item.getItem()))) return true;
		}
		return false;
	}

	/** Picks up what lies around there, and cuts leaves as soon as they keep it from something. */
	private boolean gather(BlockPos around, Predicate<ItemEntity> what) {
		return (buried != null || pickup.hasFailed()) && openUp(around) || pickup.collect(around, new Vec3(COLLECT_RANGE, LOW + 1, COLLECT_RANGE), what) || openUp(around);
	}

	/** Around a short trunk the leaves hang so low that nobody gets to a log below them. Cuts those on the straight way there. */
	private boolean openUp(BlockPos around) {
		if (buried == null) {
			if (isAxeWorn() || hands.freeSlots() == 0) return false;
			buried = fallen(around).stream().filter(item -> !freed.contains(new Freed(item.getId(), item.blockPosition()))).min(Comparator.comparingDouble(item -> item.distanceToSqr(player()))).orElse(null);
			if (buried == null) return false;
			buriedAt = buried.blockPosition();
			leafGoal = null;
		}
		BlockPos leaf = null;
		if (buried.isAlive()) {
			BlockPos below = holder(buried);
			leaf = below != null && below.getY() > feet().getY() ? below : firstLeaves(feet(), buried.blockPosition());
		}
		if (cutLeaf(leaf)) return true;
		// The way is open, or nothing more can be done about it.
		freed.add(new Freed(buried.getId(), buriedAt));
		buried = null;
		pickup.again();
		return true;
	}

	/** Cuts these leaves, or those before them. @return whether it is at it */
	private boolean cutLeaf(BlockPos leaf) {
		if (leaf == null) return false;
		var hit = Sight.first(player().getEyePosition(), leaf);
		if (hit == null || !isLeaves(state(hit.getBlockPos())) || miner.isRefused(hit.getBlockPos())) {
			if (leafGoal == null) leafGoal = Goal.reach(leaf);
			return walker.go(leafGoal) == Walker.State.WALKING;
		}
		Miner.State mined = miner.mine(hit.getBlockPos(), Lumberjack::isLeaves);
		if (mined != Miner.State.MINING && mined != Miner.State.DONE) return false;
		leafGoal = null;
		opened |= mined == Miner.State.DONE;
		return true;
	}

	/** Walks to the goal at this log. The leaves of some trees hang down to the ground, and it cuts its way through them if there is no other. */
	private Walker.State walkTo(BlockPos log) {
		if (!overgrown) {
			Walker.State state = walker.go(goal);
			if (state != Walker.State.STUCK) return state;
			overgrown = true;
			opened = false;
			leafGoal = null;
		}
		if (cutLeaf(firstLeaves(feet(), log.atY(base.getFirst().getY())))) return Walker.State.WALKING;
		overgrown = false;
		return opened ? Walker.State.WALKING : Walker.State.STUCK;
	}

	/** The first leaves at the height of a player who walks straight there, or null if there are none before something else. */
	private BlockPos firstLeaves(BlockPos from, BlockPos to) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(from.getX(), to.getY(), from.getZ());
		while (true) {
			for (BlockPos part : List.of(pos.above(), pos.immutable())) {
				BlockState state = state(part);
				if (isLeaves(state)) return part;
				if (!state.getCollisionShape(client.level, part).isEmpty()) return null;
			}
			int dx = to.getX() - pos.getX();
			int dz = to.getZ() - pos.getZ();
			if (dx == 0 && dz == 0) return null;
			if (Math.abs(dx) >= Math.abs(dz)) pos.move(Integer.signum(dx), 0, 0);
			else pos.move(0, 0, Integer.signum(dz));
		}
	}

	/** Logs that landed on the leaves fall down when the leaves below them are gone. */
	private boolean shakeDown() {
		Vec3 eyes = player().getEyePosition();
		for (ItemEntity item : client.level.getEntitiesOfClass(ItemEntity.class, new AABB(player().blockPosition()).inflate(5), item -> item.onGround() && item.getY() > base.getFirst().getY() + LOW && item.getItem().is(ItemTags.LOGS))) {
			BlockPos leaves = holder(item);
			if (leaves == null || Sight.first(eyes, leaves) == null || miner.isRefused(leaves)) continue;
			if (miner.mine(leaves, Lumberjack::isLeaves) != Miner.State.MINING) continue;
			return true;
		}
		return false;
	}

	/** The leaves that it lies on, or null. It can hang on the very edge of them, with its middle over nothing. */
	private BlockPos holder(ItemEntity item) {
		AABB box = item.getBoundingBox();
		int y = Mth.floor(box.minY - 0.1);
		return BlockPos.betweenClosedStream(Mth.floor(box.minX), y, Mth.floor(box.minZ), Mth.floor(box.maxX), y, Mth.floor(box.maxZ))
				.filter(pos -> isLeaves(state(pos))).map(BlockPos::immutable).min(Comparator.comparingDouble(pos -> pos.distToCenterSqr(item.position()))).orElse(null);
	}

	/** How far up it is. */
	private int height() {
		return ground == null ? 0 : Math.max(0, feet().getY() - ground.getY());
	}

	/** Logs, and saplings as long as there are not enough to plant everything twice. A log is worth eight sticks, so those are only taken in passing. Saplings up in the leaves come down by themselves. */
	private boolean isWorthTheWay(ItemEntity item) {
		ItemStack stack = item.getItem();
		if (stack.is(ItemTags.LOGS)) return true;
		if (!stack.is(ItemTags.SAPLINGS) || item.getY() >= base.getFirst().getY() + LOW) return false;
		return hands.count(held -> held.is(stack.getItem())) < 2 * Math.max(base.size(), patch.stream().mapToInt(List::size).sum());
	}

	// Finding

	private boolean isLog(BlockState state) {
		return state.is(BlockTags.LOGS);
	}

	private static boolean isLeaves(BlockState state) {
		return state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT);
	}

	/** Whether a log of this wood stands on the ground there. */
	private boolean isFoot(BlockPos pos) {
		return isSameWood(state(pos)) && state(pos.below()).is(BlockTags.SUPPORTS_VEGETATION);
	}

	private boolean isYoungSpruce(BlockPos pos) {
		return state(pos).is(Blocks.SPRUCE_SAPLING) && wood(kind).equals("spruce");
	}

	/** How many logs are above the spots of a big tree. */
	private int standing(Tree tree) {
		int count = 0;
		for (BlockPos spot : tree.spots()) for (int up = 0; up <= HIGHEST; up++) if (isSameWood(state(spot.above(up)), tree.kind())) count++;
		return count;
	}

	/** What is left of this tree and of the others in its patch. A plugin may go through all of them layer by layer. */
	private int standing() {
		return left.size() + standingOthers();
	}

	private int standingOthers() {
		return patches.stream().filter(tree -> !done.containsAll(tree.spots())).mapToInt(this::standing).sum();
	}

	private boolean isHere(Tree tree) {
		BlockPos spot = tree.spots().getFirst();
		return tree.where() == client.level.dimension() && client.level.isLoaded(spot) && spot.closerToCenterThan(player().position(), config.treeRange + COLLECT_RANGE);
	}

	/** Whether it lost some of its feet, but not all of it. */
	private boolean isHanging(Tree tree) {
		return tree.spots().stream().anyMatch(spot -> !isSameWood(state(spot), tree.kind())) && standing(tree) > 0;
	}

	/** Trees of the same patch that the server took down together with the one that was cut. */
	private void noticeFelled() {
		for (Tree tree : patches) {
			if (done.containsAll(tree.spots()) || !client.level.isLoaded(tree.spots().getFirst()) || tree.spots().stream().anyMatch(spot -> isSameWood(state(spot), tree.kind())) || standing(tree) > 0) continue;
			done.addAll(tree.spots());
			felled++;
			logs += tree.size();
			STUMPS.add(new Stump(tree.where(), tree.spots().getFirst().above(LOW), System.nanoTime()));
			BARE.add(tree);
		}
	}

	/** A tree that lost its feet, but not all of it. The normal search does not see it any more. */
	private boolean findHanging() {
		for (Tree tree : patches) {
			if (done.containsAll(tree.spots()) || !isHanging(tree)) continue;
			take(tree);
			prepare();
			return true;
		}
		return false;
	}

	private void take(Tree tree) {
		kind = tree.kind();
		patch = patches.stream().map(Tree::spots).toList();
		follow(tree.spots());
		done.addAll(base);
	}

	/** Whether the server is still at other trees of the patch. */
	private boolean isStillFalling() {
		return age < fallsUntil;
	}

	/** Some plugins go through the whole patch bit by bit, also while it already collects the first logs. */
	private void watchOthers() {
		if (!reacted && before == 0 || age % WATCH_TICKS != 0) return;
		int now = standingOthers();
		if (now < others) fallsUntil = age + REACT_TICKS;
		others = now;
	}

	private boolean find() {
		int range = config.treeRange;
		List<BlockPos> found = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(start.offset(-range, -HEIGHT - lowest, -range), start.offset(range, HEIGHT, range))) {
			if (isLog(state(pos)) && state(pos.below()).is(BlockTags.SUPPORTS_VEGETATION) && !done.contains(pos)) found.add(pos.immutable());
		}
		found.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player().position())));
		for (BlockPos pos : found) {
			if (done.contains(pos) || !measure(pos)) continue;
			prepare();
			return true;
		}
		// The last ones, because a plugin often takes them together with the next tree.
		return findHanging();
	}

	private void prepare() {
		phase = Phase.CUT;
		others = -1;
		goal = null;
		ground = null;
		slips = stumbles = 0;
		gathering = gathered = again = false;
		descents = 0;
		idle = 0;
		given.clear();
		cutting = null;
		byHand = !reacted && (!config.treePlugin || standing >= MOST_STANDING);
		before = 0;
		taken = 0;
		climbs = false;
		due = hands.count(stack -> stack.is(ItemTags.LOGS)) + all;
	}

	/** Finds out what belongs to the tree that stands there. @return whether it is a grown tree */
	private boolean measure(BlockPos from) {
		Tree known = patches.stream().filter(tree -> tree.spots().contains(from) && !done.containsAll(tree.spots())).findFirst().orElse(null);
		if (known != null) {
			// Where the server took a part of the patch, what is left does not show the squares any more.
			take(known);
			return true;
		}
		kind = state(from).getBlock();
		Field field = Field.at(client.level, from);
		if (field != null && field.isEven()) {
			use(field, kind);
			known = patches.stream().filter(tree -> tree.spots().contains(from)).findFirst().orElseThrow();
			take(known);
			return true;
		}
		// Some spots of the patch may not have grown yet.
		patch = Patch.trees(from, pos -> isFoot(pos) || isYoungSpruce(pos), pos -> isSameWood(state(pos)));
		int leaves = follow(patch.stream().filter(tree -> tree.contains(from)).findFirst().orElseThrow());
		done.addAll(base);
		if (patch.size() == 1) done.addAll(left.stream().filter(this::isFoot).toList());
		if (left.size() > BIGGEST_TREE || leaves < FEWEST_LEAVES) return false;
		for (List<BlockPos> spots : patch.size() > 1 ? patch : List.of(List.copyOf(base))) {
			if (patch.size() > 1 && spots.size() < Patch.SQUARE || spots.stream().noneMatch(this::isFoot) || patches.stream().anyMatch(tree -> tree.spots().contains(spots.getFirst()))) continue;
			Tree tree = new Tree(client.level.dimension(), kind, spots, 0, System.nanoTime());
			patches.add(new Tree(tree.where(), kind, spots, standing(tree), tree.at()));
		}
		return true;
	}

	/** Remembers every tree of a field, and has what is bare there planted. */
	private void use(Field field, Block kind) {
		if (!fields.add(field)) return;
		List<BlockPos> spots = field.spots();
		Block grown = spots.stream().map(spot -> state(spot)).filter(this::isLog).findFirst().map(BlockState::getBlock).orElse(kind);
		patches.removeIf(tree -> isHere(tree) && field.contains(tree.spots().getFirst()));
		for (List<BlockPos> tree : field.trees()) {
			Tree whole = new Tree(client.level.dimension(), grown, tree, 0, System.nanoTime());
			int size = standing(whole);
			patches.add(new Tree(whole.where(), grown, tree, size, whole.at()));
			if (size == 0) done.addAll(tree);
		}
		GrindWorker.LOGGER.info("The trees stand on a field of {} at {}, which takes {} saplings", field.describe(), field.corner().toShortString(), field.size());
	}

	/** Follows the logs of one tree, but not into the next one of the same patch. @return how many leaves are around them */
	private int follow(List<BlockPos> spots) {
		left.clear();
		columns.clear();
		base.clear();
		base.addAll(spots);
		// Trunks in the middle of a patch have other trunks around them, and the leaves are a bit further away.
		int leavesWithin = patch.size() > 1 && spots.size() == Patch.SQUARE ? 2 : 1;
		Deque<BlockPos> open = new ArrayDeque<>();
		for (BlockPos spot : spots) {
			for (int up = 0; up <= (patch.size() > 1 || !isSameWood(state(spot)) ? HIGHEST : 0); up++) {
				BlockPos pos = spot.above(up);
				if (isSameWood(state(pos)) && left.add(pos)) open.add(pos);
			}
		}
		Set<BlockPos> leaves = new HashSet<>();
		while (!open.isEmpty() && left.size() <= BIGGEST_TREE) {
			BlockPos pos = open.poll();
			for (BlockPos next : BlockPos.betweenClosed(pos.offset(-leavesWithin, -1, -leavesWithin), pos.offset(leavesWithin, 1, leavesWithin))) {
				BlockState state = state(next);
				if (isLeaves(state)) leaves.add(next.immutable());
				if (!isSameWood(state) || next.distChessboard(pos) > 1 || left.contains(next) || isOfAnother(next)) continue;
				BlockPos log = next.immutable();
				left.add(log);
				open.add(log);
			}
		}
		all = left.size();
		return leaves.size();
	}

	/** Whether this log belongs to another tree of the patch. */
	private boolean isOfAnother(BlockPos log) {
		return patch.size() > 1 && columns.computeIfAbsent(log.atY(0), column -> !base.contains(Patch.owner(patch, column).getFirst()));
	}

	/** Also bark on all sides and stripped logs of the same tree. */
	private boolean isSameWood(BlockState state) {
		return isSameWood(state, kind);
	}

	private boolean isSameWood(BlockState state, Block kind) {
		return isLog(state) && (state.is(kind) || wood(state.getBlock()).equals(wood(kind)));
	}

	private static String wood(Block log) {
		return BuiltInRegistries.BLOCK.getKey(log).getPath().replace("stripped_", "").replace("_log", "").replace("_wood", "");
	}

	private boolean isInTheWay(BlockState state) {
		return isLeaves(state) || isSameWood(state);
	}

	// Cutting

	private void cut() {
		int had = left.size();
		left.removeIf(pos -> !isSameWood(state(pos)));
		taken += had - left.size();
		if (client.level.getGameTime() % CUT_TICKS == 0 && taken > 0) taken--;
		if (byHand && !reacted && taken >= MOST_TAKEN) {
			GrindWorker.LOGGER.info("The server takes logs by itself, so one log for each tree is enough here");
			reacted = true;
		}
		if (byHand && reacted && height() == 0 && !tower.isBusy() && !climbs) {
			byHand = false;
			before = standing();
			waited = 0;
			fell = true;
		}
		if (isAxeWorn() || hands.freeSlots() == 0) {
			phase = Phase.DOWN;
			return;
		}
		int held = hands.count(this::isClimbable);
		if (left.size() != lastLeft || held != lastHeld) idle = 0;
		lastLeft = left.size();
		lastHeld = held;
		if (++idle > IDLE_TICKS) {
			phase = Phase.DOWN;
			return;
		}
		if (!byHand) {
			cutOne();
			return;
		}
		if (cutting != null) {
			boolean goes = left.contains(cutting) && !tower.isBusy() && !isUnderFeet(cutting) && canCut(cutting);
			if (goes) switch (miner.mine(cutting, this::isInTheWay)) {
				case MINING -> {
					return;
				}
				case DONE -> {
					left.remove(cutting);
					gathered = false;
					descents = 0;
				}
				case REFUSED, NO_TOOL -> given.add(cutting);
				case HIDDEN -> {}
			}
			cutting = null;
		}
		if (!tower.isBusy()) {
			cutting = left.stream().filter(pos -> !given.contains(pos) && !isUnderFeet(pos) && canCut(pos)).min(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player().getEyePosition()))).orElse(null);
			if (cutting != null) return;
		}
		BlockPos next = left.stream().filter(pos -> !given.contains(pos) && !isUnderFeet(pos)).min(Comparator.comparingInt(BlockPos::getY)).orElse(null);
		if (next == null) {
			phase = Phase.DOWN;
			return;
		}
		approach(next);
	}

	/** Cuts the lowest log and leaves the rest of the tree to the server. */
	private void cutOne() {
		if (left.isEmpty()) {
			standing = 0;
			phase = Phase.DOWN;
			return;
		}
		if (before > 0) {
			// Some plugins take the tree down bit by bit.
			int now = standing();
			boolean reacts = now < before;
			if (reacts) waited = 0;
			before = now;
			fell |= reacts;
			reacted |= reacts;
			if (++waited <= REACT_TICKS) return;
			before = 0;
			if (!fell) {
				standing++;
				GrindWorker.LOGGER.info("The server left {} logs of the tree at {} standing, so they are cut one by one ({})", left.size(), base.getFirst().toShortString(), Pulse.describe());
				byHand = true;
				return;
			}
		}
		BlockPos lowest = cutting != null && left.contains(cutting) ? cutting : left.stream().min(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(pos -> pos.distToCenterSqr(player().position()))).orElseThrow();
		if (!lowest.equals(cutting)) {
			cutting = lowest;
			goal = null;
		}
		if (canCut(lowest)) {
			Miner.State mined = miner.mine(lowest, this::isInTheWay);
			switch (mined) {
				case MINING -> {}
				case DONE -> {
					left.remove(lowest);
					cutting = null;
					goal = null;
					fell = false;
					waited = 0;
					before = standing();
				}
				case REFUSED, NO_TOOL, HIDDEN -> {
					GrindWorker.LOGGER.info("The lowest log at {} can't be cut from {} ({}), so it tries the others", lowest.toShortString(), player().position(), mined);
					byHand = true;
				}
			}
			return;
		}
		if (goal == null) {
			goal = Goal.reach(lowest);
			overgrown = false;
		}
		if (walkTo(lowest) == Walker.State.WALKING) return;
		// What is left is too high up.
		cutting = null;
		goal = null;
		if (reacted && patches.stream().anyMatch(tree -> !done.containsAll(tree.spots()) && isSameWood(state(tree.spots().getFirst()), tree.kind()))) {
			// The next tree may take it along.
			done.removeAll(base);
			all = 0;
			left.clear();
			collectNow();
			return;
		}
		GrindWorker.LOGGER.info("The lowest of {} logs, at {}, is out of reach from {}, so they are cut one by one ({})", left.size(), lowest.toShortString(), player().position(), Pulse.describe());
		byHand = true;
		climbs = true;
	}

	private boolean isUnderFeet(BlockPos pos) {
		return ground != null && pos.getX() == feet().getX() && pos.getZ() == feet().getZ() && pos.getY() < feet().getY();
	}

	private boolean canCut(BlockPos pos) {
		var hit = Sight.first(player().getEyePosition(), pos);
		if (hit == null || miner.isRefused(hit.getBlockPos())) return false;
		BlockState state = state(hit.getBlockPos());
		return hit.getBlockPos().equals(pos) || isInTheWay(state) && (isLeaves(state) || !isOfAnother(hit.getBlockPos()));
	}

	/** Gets to where the next log is in reach: on foot, or up inside the trunk. */
	private void approach(BlockPos log) {
		if (height() == 0 && !tower.isBusy()) {
			ground = null;
			if (gathering) {
				if (pickup.collect(base.getFirst().above(LOW), new Vec3(COLLECT_RANGE, LOW + 1, COLLECT_RANGE), this::isWorthTheWay)) return;
				gathering = false;
				goal = null;
				walker.reset();
			}
			if (goal == null) {
				overgrown = false;
				// Under it, or beside it if that is where the ground is. The trunk itself is the best place to climb.
				List<BlockPos> trunk = base.stream().filter(pos -> (state(pos).isAir() || state(pos).is(BlockTags.SAPLINGS)) && state(pos.above()).isAir()).toList();
				boolean high = log.getY() > base.getFirst().getY() + 3;
				goal = high && !trunk.isEmpty() && Math.hypot(log.getX() - trunk.getFirst().getX(), log.getZ() - trunk.getFirst().getZ()) < 4 ? Goal.near(trunk.getFirst(), 0)
						: new Goal() {
					@Override
					public Area area() {
						return new Area(log.atY(base.getFirst().getY()), 3.5, this::reached);
					}

					@Override
					public boolean reached(BlockPos feet) {
						// Not up on the leaves, from where there may be no way back.
						return left(feet) == 0 && feet.getY() <= base.getFirst().getY() + 1;
					}

					@Override
					public double left(BlockPos feet) {
						return Math.max(0, Math.hypot(feet.getX() - log.getX(), feet.getZ() - log.getZ()) - 2.5);
					}
				};
			}
			switch (walkTo(log)) {
				case WALKING -> {
					return;
				}
				case STUCK -> {
					goal = null;
					given.add(log);
					return;
				}
				case THERE -> {}
			}
			// Everything that can be cut from here is gone. The logs on the ground are needed to climb.
			int climb = left.stream().mapToInt(BlockPos::getY).max().orElse(0) - feet().getY() - EASY_REACH;
			if (!gathered && hands.count(this::isClimbable) < climb) {
				gathered = true;
				gathering = true;
				return;
			}
			if (!hands.has(this::isClimbable)) {
				given.add(log);
				return;
			}
		}
		if (log.getY() < feet().getY() - 1 || height() >= HIGHEST) {
			// It is below, and it is not visible from up here.
			given.add(log);
			return;
		}
		if (ground == null) ground = feet();
		if (climbAt > client.level.getGameTime()) return;
		if (!tower.isBusy() && height() > 0 && !hands.has(this::isClimbable) && descents < MOST_DESCENTS) {
			// The rest of the logs fell down.
			again = true;
			descents++;
			phase = Phase.DOWN;
			return;
		}
		switch (tower.up(this::isClimbable, state -> isInTheWay(state) || state.is(BlockTags.SAPLINGS) || state.is(BlockTags.FLOWERS))) {
			case WORKING -> {}
			case DONE -> slips = 0;
			case FAILED -> {
				// On a slow server a block may come late.
				if (++slips > MOST_SLIPS) given.add(log);
				else climbAt = client.level.getGameTime() + SLIP_TICKS;
			}
		}
	}

	private boolean isClimbable(ItemStack stack) {
		if (reacted) return tower.isClimbable(stack);
		return stack.getItem() instanceof BlockItem item && isSameWood(item.getBlock().defaultBlockState()) || tower.isClimbable(stack);
	}

	private void down() {
		if (height() > 0 || tower.isBusy()) {
			// From up here it gets to logs on the leaves that are out of reach from the ground.
			if (!tower.isBusy() && hands.freeSlots() > 0 && shakeDown()) return;
			if (climbAt > client.level.getGameTime()) return;
			switch (tower.down()) {
				case WORKING -> {}
				case DONE -> stumbles = 0;
				case FAILED -> {
					// On a slow server a block may be there again for a moment.
					if (++stumbles > MOST_SLIPS) {
						fail("I can't get down safely from here, " + progress());
						return;
					}
					miner.expectNew(feet().below());
					climbAt = client.level.getGameTime() + SLIP_TICKS;
				}
			}
			return;
		}
		ground = null;
		goal = null;
		left.removeIf(pos -> !isSameWood(state(pos)));
		if (again && idle <= IDLE_TICKS) {
			again = false;
			gathered = false;
			phase = Phase.CUT;
			return;
		}
		// Those that were out of reach up there may be in reach from the ground now.
		if (idle <= IDLE_TICKS && !isAxeWorn() && hands.freeSlots() > 0 && given.removeIf(pos -> left.contains(pos) && isSameWood(state(pos)) && canCut(pos) && !miner.isRefused(pos))) {
			phase = Phase.CUT;
			return;
		}
		// A full bag or a worn axe leaves the rest for later, so this one is not done yet.
		if (!left.isEmpty() && (hands.freeSlots() == 0 || isAxeWorn())) done.removeAll(base);
		else felled++;
		GrindWorker.LOGGER.info("Felled the tree at {}: {} of {} logs, {}", base.getFirst().toShortString(), all - left.size(), all, byHand ? "one by one" : "with one cut");
		STUMPS.add(new Stump(client.level.dimension(), base.getFirst().above(LOW), System.nanoTime()));
		logs += all - left.size();
		if (hands.freeSlots() > 0 && !isAxeWorn() && !hands.has(this::isClimbable)) tooHigh += left.size();
		all = 0;
		left.clear();
		collectNow();
	}

	private void collectNow() {
		others = standingOthers();
		phase = Phase.COLLECT;
		if (reacted && left.isEmpty() && base.size() == Patch.SQUARE) {
			// Logs lie there for five minutes, but trees can only grow once they are planted.
			noticeFelled();
			stump = List.copyOf(base);
			if (BARE.stream().noneMatch(tree -> tree.spots().equals(stump))) BARE.add(new Tree(client.level.dimension(), kind, stump, 0, System.nanoTime()));
			plantsFirst = true;
			phase = Phase.PLANT;
		}
		waited = 0;
		pickup.expect();
	}

	// Planting

	private void beginPlanting() {
		phase = Phase.REPLANT;
		triedFrom.clear();
		unplanted.clear();
		ticks = 0;
		goal = null;
	}

	/** Where nothing grows yet, though it could. */
	private List<BlockPos> bare(List<BlockPos> spots) {
		return spots.stream().filter(pos -> state(pos).isAir() && state(pos.below()).is(BlockTags.SUPPORTS_VEGETATION)).toList();
	}

	/** The nearest tree that can be planted again with what is in the bag. */
	private Tree plantable() {
		BARE.removeIf(tree -> System.nanoTime() - tree.at() > BARE_NANOS || tree.where() == client.level.dimension() && client.level.isLoaded(tree.spots().getFirst()) && bare(tree.spots()).isEmpty());
		return BARE.stream().filter(tree -> tree.where() == client.level.dimension() && tree.spots().getFirst().closerToCenterThan(player().position(), config.treeRange + COLLECT_RANGE))
				.filter(tree -> hands.count(stack -> stack.is(sapling(tree.kind()))) >= bare(tree.spots()).size())
				.min(Comparator.comparingDouble(tree -> tree.spots().getFirst().distToCenterSqr(player().position()))).orElse(null);
	}

	/** Saplings can break again, for example where it climbed up to the next tree. */
	private void findBroken() {
		for (Tree tree : patches) {
			BlockPos spot = tree.spots().getFirst();
			if (!done.containsAll(tree.spots()) || BARE.stream().anyMatch(bare -> bare.spots().getFirst().equals(spot)) || !isHere(tree) || standing(tree) > 0 || bare(tree.spots()).isEmpty()) continue;
			if (mended.merge(spot, 1, Integer::sum) <= MOST_MENDS) BARE.add(new Tree(tree.where(), tree.kind(), tree.spots(), 0, System.nanoTime()));
		}
	}

	private boolean plantMore() {
		findBroken();
		Tree tree = plantable();
		if (tree == null) return false;
		BARE.remove(tree);
		kind = tree.kind();
		base.clear();
		base.addAll(tree.spots());
		beginPlanting();
		return true;
	}

	/** What grows into this tree. */
	private static Item sapling(Block kind) {
		String wood = wood(kind);
		String name = wood.equals("mangrove") ? "mangrove_propagule" : wood + "_sapling";
		return BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(name)).orElse(Items.AIR);
	}

	private void replant() {
		Item sapling = sapling(kind);
		List<BlockPos> open = bare(base);
		// One spruce sapling alone becomes a thin tree that is not worth it.
		boolean thin = sapling == Items.SPRUCE_SAPLING && (base.size() < Patch.SQUARE || ticks == 0 && hands.count(stack -> stack.is(sapling)) < open.size());
		if (ticks == 0 && base.size() == Patch.SQUARE && sapling != Items.AIR && hands.count(stack -> stack.is(sapling)) < open.size()) {
			BARE.add(new Tree(client.level.dimension(), kind, List.copyOf(base), 0, System.nanoTime()));
		}
		if (open.isEmpty() || thin || sapling == Items.AIR || !hands.has(stack -> stack.is(sapling)) || ++ticks > REPLANT_TICKS) {
			phase = plantsFirst ? Phase.PLANT : Phase.FIND;
			return;
		}
		if (goal == null) goal = Goal.where(base.getFirst(), 4, feet -> !base.contains(feet) && !triedFrom.contains(feet) && open.stream().allMatch(pos -> feet.distSqr(pos) <= 12));
		if (walker.go(goal) == Walker.State.WALKING) return;
		// The furthest first, because a sapling hides what is behind it.
		BlockPos next = open.stream().filter(pos -> !unplanted.contains(pos)).max(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player().getEyePosition()))).orElse(null);
		if (next == null) {
			// Another place to stand may do.
			triedFrom.add(feet());
			unplanted.clear();
			goal = null;
			walker.reset();
			if (triedFrom.size() > MOST_PLANTING_PLACES) phase = plantsFirst ? Phase.PLANT : Phase.FIND;
		} else if (placer.place(next, stack -> stack.is(sapling), state -> true) == Placer.State.CANT) {
			unplanted.add(next);
		}
	}
}
