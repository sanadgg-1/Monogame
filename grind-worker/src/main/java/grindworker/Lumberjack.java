package grindworker;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Fells whole trees, also big spruces: climbs inside the trunk on its own logs and digs itself down again. */
public final class Lumberjack extends Job {
	private static final int HEIGHT = 8;
	private static final int BIGGEST_TREE = 600;
	/** Houses have logs too, but not with leaves that would wither. */
	private static final int FEWEST_LEAVES = 4;
	private static final int REPLANT_TICKS = 60;
	/** Read by Auto Replant: no saplings until this {@link System#nanoTime()}. */
	private static final String HOLD = "autoreplant:hold_until";
	/** Longer than a meal, during which the job stands still. */
	private static final long HOLD_NANOS = 10_000_000_000L;
	private static final int MOST_PLANTING_PLACES = 3;
	private static final int SQUARE = 4;
	private static final int HIGHEST = 48;
	/** Things up to here are picked up from the ground. */
	private static final int LOW = 2;
	private static final int COLLECT_RANGE = 9;
	/** Logs this far above the feet can be cut without climbing. */
	private static final int EASY_REACH = 4;
	private static final int MOST_DESCENTS = 3;
	private static final int MOST_SLIPS = 4;
	private static final int SLIP_TICKS = 20;
	/** After so long without a log cut or picked up it leaves the rest of the tree. */
	private static final int IDLE_TICKS = 20 * 60;

	private enum Phase { FIND, CUT, DOWN, COLLECT, REPLANT }

	private final int wanted;
	private final BooleanSupplier enough;
	private Phase phase = Phase.FIND;
	private BlockPos start;
	private int felled;
	/** Of the trees before this one. */
	private int logs;
	private boolean usesAxe;
	private Block kind;
	private final List<BlockPos> base = new ArrayList<>();
	private final Set<BlockPos> left = new HashSet<>();
	private final Set<BlockPos> given = new HashSet<>();
	private final Set<BlockPos> done = new HashSet<>();
	/** Spots that could not be planted from here, and where that was tried from. */
	private final Set<BlockPos> unplanted = new HashSet<>();
	private final Set<BlockPos> triedFrom = new HashSet<>();
	private BlockPos cutting;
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
	private long climbAt;
	/** What it had and what was left when it last got further, and for how long it has not. */
	private int lastLeft;
	private int lastHeld;
	private int idle;
	/** How many logs this tree had. */
	private int all;
	private int ticks;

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

	@Override
	public String progress() {
		return felled + " of " + count(wanted, "tree", "trees") + ", " + count(logs + all - left.size(), "log", "logs");
	}

	@Override
	protected boolean canPause() {
		return !tower.isBusy();
	}

	@Override
	protected String begin() {
		start = feet();
		usesAxe = hands.has(stack -> stack.is(ItemTags.AXES));
		pickup = new Pickup(walker, hands);
		return find() ? null : "there is no tree within " + config.treeRange + " blocks";
	}

	private boolean isAxeWorn() {
		return usesAxe && hands.toolFor(kind.defaultBlockState()) < 0;
	}

	@Override
	protected void tick() {
		// The trunk is the best place to climb, so the saplings have to wait until the player is down again.
		hold(phase == Phase.REPLANT ? 0 : HOLD_NANOS);
		switch (phase) {
			case FIND -> {
				if (felled >= wanted || enough.getAsBoolean()) done(progress());
				else if (hands.freeSlots() == 0) done(progress() + ", your bag is full");
				else if (isAxeWorn()) done(progress() + ", no axe is left that is not about to break");
				else if (!find()) done(progress() + ", there are no more trees within " + config.treeRange + " blocks");
			}
			case CUT -> cut();
			case DOWN -> down();
			case COLLECT -> {
				if (hands.freeSlots() == 0 || !pickup.collect(base.getFirst().above(LOW), new Vec3(COLLECT_RANGE, LOW + 1, COLLECT_RANGE), this::isFromTree) && !shakeDown()) {
					phase = Phase.REPLANT;
					triedFrom.clear();
					unplanted.clear();
					ticks = 0;
					goal = null;
				}
			}
			case REPLANT -> replant();
		}
	}

	@Override
	protected void end() {
		hold(0);
	}

	private static void hold(long nanos) {
		FabricLoader.getInstance().getObjectShare().put(HOLD, System.nanoTime() + nanos);
	}

	/** Logs that landed on the leaves fall down when the leaves below them are gone. */
	private boolean shakeDown() {
		Vec3 eyes = player().getEyePosition();
		for (ItemEntity item : client.level.getEntitiesOfClass(ItemEntity.class, new AABB(player().blockPosition()).inflate(5), item -> item.onGround() && item.getY() > base.getFirst().getY() + LOW && item.getItem().is(ItemTags.LOGS))) {
			BlockPos leaves = item.blockPosition().below();
			if (!isLeaves(state(leaves)) || Sight.first(eyes, leaves) == null || miner.isRefused(leaves)) continue;
			if (miner.mine(leaves, Lumberjack::isLeaves) != Miner.State.MINING) continue;
			return true;
		}
		return false;
	}

	/** How far up it is. */
	private int height() {
		return ground == null ? 0 : Math.max(0, feet().getY() - ground.getY());
	}

	private boolean isFromTree(ItemStack stack) {
		return stack.is(ItemTags.LOGS) || stack.is(ItemTags.SAPLINGS) || stack.is(Items.STICK) || stack.is(Items.APPLE);
	}

	// Finding

	private boolean isLog(BlockState state) {
		return state.is(BlockTags.LOGS);
	}

	private static boolean isLeaves(BlockState state) {
		return state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT);
	}

	private boolean find() {
		int range = config.treeRange;
		List<BlockPos> found = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(start.offset(-range, -HEIGHT, -range), start.offset(range, HEIGHT, range))) {
			if (isLog(state(pos)) && state(pos.below()).is(BlockTags.SUPPORTS_VEGETATION) && !done.contains(pos)) found.add(pos.immutable());
		}
		found.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player().position())));
		for (BlockPos pos : found) {
			if (done.contains(pos) || !measure(pos)) continue;
			phase = Phase.CUT;
			goal = null;
			ground = null;
			slips = 0;
			gathering = gathered = again = false;
			descents = 0;
			idle = 0;
			given.clear();
			cutting = null;
			return true;
		}
		return false;
	}

	/** Follows the logs of a tree. @return whether it is a grown tree */
	private boolean measure(BlockPos from) {
		kind = state(from).getBlock();
		left.clear();
		base.clear();
		Deque<BlockPos> open = new ArrayDeque<>(List.of(from));
		Set<BlockPos> leaves = new HashSet<>();
		left.add(from);
		while (!open.isEmpty()) {
			BlockPos pos = open.poll();
			for (BlockPos next : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
				BlockState state = state(next);
				if (isLeaves(state)) leaves.add(next.immutable());
				if (!isSameWood(state) || left.contains(next)) continue;
				BlockPos log = next.immutable();
				left.add(log);
				open.add(log);
			}
			if (left.size() > BIGGEST_TREE) break;
		}
		all = left.size();
		left.stream().filter(pos -> state(pos.below()).is(BlockTags.SUPPORTS_VEGETATION) && pos.getY() == from.getY() && pos.distManhattan(from) <= 2).forEach(base::add);
		done.addAll(left.stream().filter(pos -> state(pos.below()).is(BlockTags.SUPPORTS_VEGETATION)).toList());
		return left.size() <= BIGGEST_TREE && leaves.size() >= FEWEST_LEAVES;
	}

	/** Also bark on all sides and stripped logs of the same tree. */
	private boolean isSameWood(BlockState state) {
		return isLog(state) && wood(state.getBlock()).equals(wood(kind));
	}

	private static String wood(Block log) {
		return BuiltInRegistries.BLOCK.getKey(log).getPath().replace("stripped_", "").replace("_log", "").replace("_wood", "");
	}

	private boolean isInTheWay(BlockState state) {
		return isLeaves(state) || isSameWood(state);
	}

	// Cutting

	private void cut() {
		left.removeIf(pos -> !isSameWood(state(pos)));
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
		if (cutting != null) {
			boolean goes = left.contains(cutting) && !tower.isBusy() && !isUnderFeet(cutting);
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

	private boolean isUnderFeet(BlockPos pos) {
		return ground != null && pos.getX() == feet().getX() && pos.getZ() == feet().getZ() && pos.getY() < feet().getY();
	}

	private boolean canCut(BlockPos pos) {
		var hit = Sight.first(player().getEyePosition(), pos);
		return hit != null && !miner.isRefused(hit.getBlockPos()) && (hit.getBlockPos().equals(pos) || isInTheWay(state(hit.getBlockPos())));
	}

	/** Gets to where the next log is in reach: on foot, or up inside the trunk. */
	private void approach(BlockPos log) {
		if (height() == 0 && !tower.isBusy()) {
			ground = null;
			if (gathering) {
				if (pickup.collect(base.getFirst().above(LOW), new Vec3(COLLECT_RANGE, LOW + 1, COLLECT_RANGE), this::isFromTree)) return;
				gathering = false;
				goal = null;
				walker.reset();
			}
			if (goal == null) {
				// Under it, or beside it if that is where the ground is. The trunk itself is the best place to climb.
				List<BlockPos> trunk = base.stream().filter(pos -> state(pos).isAir() && state(pos.above()).isAir()).toList();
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
			switch (walker.go(goal)) {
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
		return stack.getItem() instanceof BlockItem item && isSameWood(item.getBlock().defaultBlockState()) || Tower.isSpare(stack);
	}

	private void down() {
		if (height() > 0 || tower.isBusy()) {
			// From up here it gets to logs on the leaves that are out of reach from the ground.
			if (!tower.isBusy() && hands.freeSlots() > 0 && shakeDown()) return;
			if (tower.down() == Tower.State.FAILED) fail("I can't get down safely from here, " + progress());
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
		felled++;
		logs += all - left.size();
		all = 0;
		left.clear();
		phase = Phase.COLLECT;
		pickup.expect();
	}

	// Planting

	/** What grows into this tree. */
	private Item sapling() {
		String wood = wood(kind);
		String name = wood.equals("mangrove") ? "mangrove_propagule" : wood + "_sapling";
		return BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(name)).orElse(Items.AIR);
	}

	private void replant() {
		Item sapling = sapling();
		List<BlockPos> open = base.stream().filter(pos -> state(pos).isAir() && state(pos.below()).is(BlockTags.SUPPORTS_VEGETATION)).toList();
		// One spruce sapling alone becomes a thin tree that is not worth it.
		boolean thin = sapling == Items.SPRUCE_SAPLING && (base.size() < SQUARE || ticks == 0 && hands.count(stack -> stack.is(sapling)) < open.size());
		if (open.isEmpty() || thin || sapling == Items.AIR || !hands.has(stack -> stack.is(sapling)) || ++ticks > REPLANT_TICKS * 3) {
			phase = Phase.FIND;
			return;
		}
		if (goal == null) goal = Goal.where(base.getFirst(), 4, feet -> !base.contains(feet) && !triedFrom.contains(feet) && open.stream().allMatch(pos -> feet.distSqr(pos) <= 12));
		if (walker.go(goal) == Walker.State.WALKING) return;
		// Auto Replant does it by itself.
		if (FabricLoader.getInstance().isModLoaded("autoreplant") && ticks < REPLANT_TICKS) return;
		// The furthest first, because a sapling hides what is behind it.
		BlockPos next = open.stream().filter(pos -> !unplanted.contains(pos)).max(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player().getEyePosition()))).orElse(null);
		if (next == null) {
			// Another place to stand may do.
			triedFrom.add(feet());
			unplanted.clear();
			goal = null;
			walker.reset();
			if (triedFrom.size() > MOST_PLANTING_PLACES) phase = Phase.FIND;
		} else if (placer.place(next, stack -> stack.is(sapling), state -> true) == Placer.State.CANT) {
			unplanted.add(next);
		}
	}
}
