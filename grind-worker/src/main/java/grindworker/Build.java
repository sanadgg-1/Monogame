package grindworker;

import grindworker.Likeness.Step;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;

/** Builds what Litematica shows, block by block from the bottom up, and brings the materials from the chests around. */
public final class Build extends Job {
	private static final int BIGGEST = 4_000_000;
	/** How long the server has to disagree with a placed block. */
	private static final int VERIFY_TICKS = 40;
	private static final int TRY_AGAIN_TICKS = 15;
	private static final int MOST_REFUSALS = 3;
	private static final int MOST_MISSES = 4;
	/** Fresh tries for places that did not work, as what was built since may help. */
	private static final int MOST_ROUNDS = 3;
	private static final int MOST_LOOKS = 3;
	private static final int MOST_CENTERING = 20;
	private static final int TRIES_PER_TICK = 24;
	private static final int TARGETS = 40;
	private static final int CHEST_RANGE = 6;
	private static final int HIGHEST_TOWER = 32;
	private static final int MOST_BAD_TOWERS = 12;
	/** So many places at once get a pillar planned. */
	private static final int TOWER_TARGETS = 8;
	private static final long NANOS_PER_TICK = 15_000_000;
	private static final int REACH = 5;
	/** How far it walks around on top of a building before it climbs somewhere else. */
	private static final int STROLL = 16;
	private static final int MOST_WAY_BACK = 3000;
	private static final int DROP_TICKS = 15;
	private static final int LONGEST_HELP = 12;
	private static final int CLEAN_UP_RANGE = 5;
	private static final int MOST_HELP_FOR_NOTHING = 12;

	private enum Phase { BUILD, FETCH, TOWER, DOWN }

	/** @param open how much is still to do within reach of its top */
	private record Pillar(int height, int open) {}

	private Litematica plan;
	private Phase phase = Phase.BUILD;
	private BlockPos home;
	private int all;
	private int before;
	private int ticks;
	private int lastAction;
	private int lastMiss;
	private int rounds;
	/** How often it went over the whole plan at the end and found something. */
	private int looks;
	/** Places that are not right yet. */
	private final Set<BlockPos> open = new HashSet<>();
	/** Placed a moment ago, and when. */
	private final Map<BlockPos, Integer> pending = new HashMap<>();
	private final Map<BlockPos, Integer> refusals = new HashMap<>();
	private final Map<BlockPos, Integer> tryAgainAt = new HashMap<>();
	/** Places it could not get to. */
	private final Set<BlockPos> given = new HashSet<>();
	private final Set<BlockPos> wrong = new HashSet<>();
	private BlockPos target;
	private Step step;
	private Goal goal;
	/** How often in a row it came to a place where nothing worked after all. */
	private int arrivals;
	private int centering;
	/** How often something looked possible and was not. */
	private final Map<BlockPos, Integer> misses = new HashMap<>();

	private final List<BlockPos> supplies = new ArrayList<>();
	private final List<BlockPos> toVisit = new ArrayList<>();
	private boolean taking;
	private boolean gotSome;
	private boolean suppliesEmpty;
	private Goal chestGoal;

	/** Spare blocks beside places that have nothing to click against. They go again afterwards. */
	private final Set<BlockPos> helpers = new LinkedHashSet<>();
	private boolean removing;
	/** Helpers that could not be taken away again. */
	private final Set<BlockPos> kept = new HashSet<>();
	private Pickup pickup;
	/** Where helpers were, whose drops still have to be picked up. */
	private final List<BlockPos> cleanUp = new ArrayList<>();
	/** How many sides of a place have been tried. */
	private final Map<BlockPos, Integer> helped = new HashMap<>();
	private int leftBeforeHelp;
	private int helpedForNothing;

	/** What a pillar is wanted for, and how many of these it has looked at. */
	private List<BlockPos> towerTargets = List.of();
	private int looked;
	/** Every spot where a pillar helps. The player takes the nearest of the best ones. */
	private final Map<BlockPos, Pillar> towers = new HashMap<>();
	/** How good a pillar has to be to walk there. Lower when there is no way to a better one. */
	private int enough;
	private BlockPos towerBase;
	private int height;
	/** Whether everything up here is done, and it goes back to the top of the pillar. */
	private boolean returning;
	/** What would cut off the way back to the pillar if it was done from up here. */
	private final Set<BlockPos> notFromUp = new HashSet<>();
	/** When the player got to the top. */
	private int topAt;
	/** Spots where a pillar did not work out. */
	private final Set<BlockPos> badTowers = new HashSet<>();

	@Override
	public String name() {
		return "Build" + (plan == null ? "" : " " + plan.name);
	}

	@Override
	public String progress() {
		return (all - left()) + " of " + count(all, "block", "blocks") + switch (phase) {
			case FETCH -> ", gets materials";
			case TOWER -> ", climbs";
			case DOWN -> ", climbs down";
			case BUILD -> "";
		};
	}

	@Override
	protected boolean canPause() {
		return !tower.isBusy();
	}

	private BlockState wanted(BlockPos pos) {
		return plan.world().getBlockState(pos);
	}

	private Step next(BlockPos pos) {
		if (!helpers.contains(pos)) return Likeness.next(state(pos), wanted(pos));
		boolean empty = state(pos).canBeReplaced();
		return removing ? empty ? Step.NOTHING : Step.WRONG : empty ? Step.PLACE : Step.NOTHING;
	}

	/** How many blocks of the plan are not there yet. */
	private int left() {
		return open.size() - (int) helpers.stream().filter(open::contains).count();
	}

	@Override
	protected String begin() {
		if (!Litematica.available()) return "install Litematica first and place a schematic with it";
		try {
			plan = Litematica.selected();
		} catch (IllegalStateException e) {
			return e.getMessage();
		}
		home = feet();
		pickup = new Pickup(walker, hands);
		long volume = plan.boxes.stream().mapToLong(box -> (long) (box.to().getX() - box.from().getX() + 1) * (box.to().getY() - box.from().getY() + 1) * (box.to().getZ() - box.from().getZ() + 1)).sum();
		if (volume > BIGGEST) return "that schematic is too big. Build it in parts";
		look();
		if (all == 0) return "there is nothing to place in the layers that Litematica shows";
		before = open.size();
		for (BlockPos pos : BlockPos.betweenClosed(home.offset(-CHEST_RANGE, -3, -CHEST_RANGE), home.offset(CHEST_RANGE, 3, CHEST_RANGE))) {
			if (!Chests.isChest(state(pos)) || state(pos).getBlock() instanceof ChestBlock && ChestBlock.isChestBlockedAt(client.level, pos)) continue;
			// Not the ones that belong to the building.
			BlockPos main = Chests.main(client.level, pos.immutable());
			if (isPlanned(pos) || supplies.contains(main)) continue;
			supplies.add(main);
		}
		suppliesEmpty = supplies.isEmpty() || !config.fetch;
		return null;
	}

	/** Goes over the whole plan. @return whether something was not right that seemed to be */
	private boolean look() {
		int before = open.size();
		all = 0;
		for (Litematica.Box box : plan.boxes) {
			for (BlockPos pos : BlockPos.betweenClosed(box.from(), box.to())) {
				if (Likeness.isSkipped(wanted(pos)) || !plan.isShown(pos)) continue;
				all++;
				if (next(pos) != Step.NOTHING) open.add(pos.immutable());
			}
		}
		return open.size() > before;
	}

	private boolean isPlanned(BlockPos pos) {
		return plan.boxes.stream().anyMatch(box -> pos.getX() >= box.from().getX() && pos.getX() <= box.to().getX() && pos.getY() >= box.from().getY() && pos.getY() <= box.to().getY() && pos.getZ() >= box.from().getZ()
				&& pos.getZ() <= box.to().getZ()) && !wanted(pos).isAir();
	}

	@Override
	protected void tick() {
		ticks++;
		if (client.gui.screen() instanceof AbstractSignEditScreen sign) sign.onClose();
		verify();
		switch (phase) {
			case FETCH -> fetch();
			case TOWER -> climb();
			case DOWN -> climbDown();
			case BUILD -> {
				if (!cleanUp.isEmpty()) cleanUp();
				else if (!helpers.isEmpty() && (open.isEmpty() || removing && helpers.stream().noneMatch(open::contains))) removeHelpers();
				else if (open.isEmpty()) finish();
				else if (!work()) travel();
			}
		}
	}

	/** Looks at what the server made of the last blocks. */
	private void verify() {
		pending.entrySet().removeIf(placed -> {
			if (ticks - placed.getValue() < VERIFY_TICKS) return false;
			BlockPos pos = placed.getKey();
			switch (next(pos)) {
				case NOTHING -> open.remove(pos);
				case PLACE -> {
					if (refusals.merge(pos, 1, Integer::sum) >= MOST_REFUSALS) given.add(pos);
				}
				default -> {}
			}
			return true;
		});
	}

	// Working from here

	/** Which items bring this place further. */
	private Predicate<ItemStack> itemFor(BlockPos pos, Step step) {
		if (helpers.contains(pos)) return this::isHelper;
		BlockState wanted = wanted(pos);
		return switch (step) {
			case POT -> stack -> stack.is(((FlowerPotBlock) wanted.getBlock()).getPotted().asItem());
			case HOE -> stack -> stack.is(ItemTags.HOES) && hands.isSound(stack);
			case SHOVEL -> stack -> stack.is(ItemTags.SHOVELS) && hands.isSound(stack);
			default -> {
				Item item = Likeness.item(wanted);
				yield item == Items.GRASS_BLOCK && !hands.has(stack -> stack.is(Items.GRASS_BLOCK)) ? stack -> stack.is(Items.DIRT) : stack -> stack.is(item);
			}
		};
	}

	private Predicate<BlockState> goodFor(BlockPos pos) {
		if (helpers.contains(pos)) return result -> true;
		BlockState wanted = wanted(pos);
		BlockState is = state(pos);
		boolean partner = wanted.getBlock() instanceof ChestBlock && wanted.getValue(ChestBlock.TYPE) != ChestType.SINGLE && state(pos.relative(ChestBlock.getConnectedDirection(wanted))).is(wanted.getBlock());
		return result -> Likeness.isGood(result, is, wanted, partner);
	}

	/** Whether it could be done now if the player stood in the right place. */
	private boolean isPossible(BlockPos pos, Step step) {
		if (step == Step.NOTHING || pending.containsKey(pos) || given.contains(pos)) return false;
		if (step == Step.WRONG) return (config.clearFirst || helpers.contains(pos)) && !state(pos).hasBlockEntity() && hands.canMine(state(pos)) && !miner.isRefused(pos);
		if (step == Step.CLICK) return true;
		BlockState below = state(pos.below());
		if (step == Step.PLACE && !helpers.contains(pos) && wanted(pos).getBlock() instanceof FallingBlock && (below.isAir() || below.canBeReplaced())) return false;
		if (step == Step.PLACE && !hasNeighbor(pos)) return false;
		if ((step == Step.HOE || step == Step.SHOVEL) && !state(pos.above()).isAir()) return false;
		return hands.has(itemFor(pos, step));
	}

	/** Blocks can't be placed in the air. */
	private boolean hasNeighbor(BlockPos pos) {
		if (!state(pos).isAir() && !(state(pos).getBlock() instanceof LiquidBlock)) return true;
		for (Direction side : Direction.values()) {
			BlockState beside = state(pos.relative(side));
			if (!beside.isAir() && !beside.canBeReplaced()) return true;
		}
		return false;
	}

	/** Whether this can be done from some place to stand. */
	private boolean works(Stance stance, BlockPos pos, Step step) {
		return switch (step) {
			case PLACE, ADD -> placer.find(stance, pos, hands.get(hands.find(itemFor(pos, step))), goodFor(pos)) != null;
			case HOE, SHOVEL -> Clicker.see(stance.eyes(), pos, Direction.UP) != null;
			case CLICK, POT, WRONG -> Sight.see(stance.eyes(), pos) != null;
			case NOTHING -> false;
		};
	}

	/** Does the next thing in reach. @return false when there is none */
	private boolean work() {
		if (target != null) {
			if (next(target) == step && doStep()) return true;
			target = null;
		}
		if (ticks - lastAction < 20 / config.blocksPerSecond) return true;
		Stance stance = Stance.now(player());
		BlockPos eyes = BlockPos.containing(stance.eyes());
		List<BlockPos> near = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(eyes.offset(-REACH, -REACH, -REACH), eyes.offset(REACH, REACH, REACH))) {
			if (open.contains(pos) && tryAgainAt.getOrDefault(pos, 0) <= ticks && pos.distToCenterSqr(stance.eyes()) < 30) near.add(pos.immutable());
		}
		near.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(pos -> pos.distToCenterSqr(stance.eyes())));
		int tries = 0;
		for (BlockPos pos : near) {
			if (notFromUp.contains(pos)) continue;
			Step next = next(pos);
			if (next == Step.NOTHING) {
				if (!pending.containsKey(pos)) open.remove(pos);
				continue;
			}
			if (!isPossible(pos, next)) continue;
			if (++tries > TRIES_PER_TICK) return true;
			if (!works(stance, pos, next)) {
				tryAgainAt.put(pos, ticks + TRY_AGAIN_TICKS);
				continue;
			}
			if (height > 0 && !leavesWayBack(pos, next)) {
				notFromUp.add(pos);
				continue;
			}
			target = pos;
			step = next;
			goal = null;
			arrivals = 0;
			placer.reset();
			return true;
		}
		// Blocks on their way to the server may open up new places.
		return false;
	}

	/** Whether the player still gets to the top of their pillar once this is done. */
	private boolean leavesWayBack(BlockPos pos, Step step) {
		if (step != Step.PLACE && step != Step.WRONG) return true;
		BlockState then = step == Step.WRONG ? Blocks.AIR.defaultBlockState() : helpers.contains(pos) ? Blocks.DIRT.defaultBlockState() : wanted(pos);
		return new PathFinder(new Terrain(client.level, pos, then), Walker.start(player()), Goal.carefully(Goal.near(towerBase.above(height), 0))).runAll(MOST_WAY_BACK);
	}

	/** @return whether it goes on with this target */
	private boolean doStep() {
		switch (step) {
			case PLACE, ADD -> {
				return switch (placer.place(target, itemFor(target, step), goodFor(target))) {
					case PLACING -> true;
					case DONE -> acted();
					case NO_ITEM, CANT -> later();
				};
			}
			case WRONG -> {
				return switch (miner.mine(target)) {
					case MINING -> true;
					case DONE -> {
						lastAction = ticks;
						yield false;
					}
					default -> later();
				};
			}
			default -> {
				if (step != Step.CLICK && !hands.hold(itemFor(target, step))) return hands.has(itemFor(target, step));
				return switch (clicker.click(target, step == Step.HOE || step == Step.SHOVEL ? Direction.UP : null)) {
					case TURNING -> true;
					case CLICKED -> acted();
					case HIDDEN -> later();
				};
			}
		}
	}

	private boolean acted() {
		lastAction = ticks;
		returning = false;
		// A repeater may need another click, but not before the server has answered.
		pending.put(target, step == Step.PLACE || step == Step.ADD && next(target) == Step.NOTHING ? ticks : ticks - VERIFY_TICKS + 8);
		for (Direction side : Direction.values()) {
			tryAgainAt.remove(target.relative(side));
			misses.remove(target.relative(side));
		}
		return false;
	}

	private boolean later() {
		lastMiss = ticks;
		tryAgainAt.put(target, ticks + TRY_AGAIN_TICKS);
		if (misses.merge(target, 1, Integer::sum) >= MOST_MISSES) given.add(target);
		return false;
	}

	// Getting to the next place

	private void travel() {
		boolean up = height > 0;
		// What did not work the first time gets another try before the way down.
		if (up && lastMiss >= topAt && ticks - lastMiss <= TRY_AGAIN_TICKS) return;
		if (goal == null) {
			if (!pending.isEmpty() && pending.values().stream().allMatch(at -> ticks - at < 5)) return;
			List<BlockPos> targets = up && returning ? List.of() : targets();
			if (up) {
				returning = targets.isEmpty();
				goal = Goal.carefully(returning ? Goal.near(towerBase.above(height), 0) : goal(targets));
			} else if (targets.isEmpty()) {
				nothingLeft();
				return;
			} else {
				goal = goal(targets);
			}
		}
		switch (walker.go(goal)) {
			case WALKING -> {}
			case THERE -> {
				if (up && returning) {
					goal = null;
					if (lastAction < topAt) badTowers.add(towerBase);
					phase = Phase.DOWN;
					return;
				}
				// The way is planned for the middle of the block, and at the edge of the reach every bit counts.
				if (arrivals > 0 && ++centering < MOST_CENTERING && !walker.center(feet(), 0.1)) return;
				centering = 0;
				tryAgainAt.clear();
				goal = null;
				if (++arrivals > 3) giveUpNearest();
			}
			case STUCK -> {
				goal = null;
				if (up) {
					if (returning) leaveTower();
					returning = true;
					return;
				}
				List<BlockPos> targets = targets();
				if (!targets.isEmpty() && !planTower(targets)) given.addAll(targets);
			}
		}
	}

	private void giveUpNearest() {
		arrivals = 0;
		targets().stream().findFirst().ifPresent(given::add);
	}

	/** There is no way back to the pillar. It goes away with the other blocks that only helped. */
	private void leaveTower() {
		for (int up = 0; up < height; up++) {
			helpers.add(towerBase.above(up));
			if (removing) open.add(towerBase.above(up));
		}
		height = 0;
		notFromUp.clear();
	}

	/** The next places to work on: the lowest first, then the nearest. On top of a pillar only what may be in reach from up there. */
	private List<BlockPos> targets() {
		List<BlockPos> possible = new ArrayList<>();
		int lowest = Integer.MAX_VALUE;
		BlockPos feet = feet();
		for (BlockPos pos : open) {
			if (height > 0 && (removing || notFromUp.contains(pos) || pos.getY() < feet.getY() - 2 || Math.hypot(pos.getX() - feet.getX(), pos.getZ() - feet.getZ()) > STROLL)) continue;
			if (pos.getY() - 1 > lowest || !isPossible(pos, next(pos))) continue;
			lowest = Math.min(lowest, pos.getY());
			possible.add(pos);
		}
		int floor = lowest;
		return possible.stream().filter(pos -> pos.getY() <= floor + 1).sorted(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player().position()))).limit(TARGETS).toList();
	}

	private Goal goal(List<BlockPos> targets) {
		Terrain terrain = new Terrain(client.level);
		return new Goal() {
			@Override
			public boolean reached(BlockPos feet) {
				Stance stance = Stance.on(feet, terrain.at(feet).floor());
				return targets.stream().filter(pos -> pos.distToCenterSqr(stance.eyes()) < 27).sorted(Comparator.comparingDouble(pos -> pos.distToCenterSqr(stance.eyes()))).limit(4)
						.anyMatch(pos -> works(stance, pos, next(pos)));
			}

			@Override
			public double left(BlockPos feet) {
				double least = Double.MAX_VALUE;
				for (BlockPos pos : targets) least = Math.min(least, feet.distSqr(pos));
				return Math.max(0, Math.sqrt(least) - REACH);
			}
		};
	}

	/** Nothing can be done with what the player carries. */
	private void nothingLeft() {
		if (!suppliesEmpty && !missing().isEmpty()) {
			phase = Phase.FETCH;
			toVisit.clear();
			toVisit.addAll(supplies);
			gotSome = false;
			return;
		}
		if (!pending.isEmpty()) return;
		// Something may have become possible in the meantime.
		if (!given.isEmpty() && rounds < MOST_ROUNDS && open.size() < before) {
			rounds++;
			before = open.size();
			given.removeIf(pos -> refusals.getOrDefault(pos, 0) < MOST_REFUSALS);
			tryAgainAt.clear();
			misses.clear();
			return;
		}
		if (!helpers.isEmpty()) {
			if (removing) {
				// It can't get to the others.
				helpers.stream().filter(open::contains).forEach(kept::add);
				helpers.removeAll(kept);
				open.removeAll(kept);
			}
			removeHelpers();
			return;
		}
		if (planHelp()) return;
		finish();
	}

	// Blocks that only help to place others

	/** Something that nobody misses and that comes off again with what the player carries. */
	private boolean isHelper(ItemStack stack) {
		return Tower.isSpare(stack) && stack.getItem() instanceof BlockItem block && hands.canMine(block.getBlock().defaultBlockState());
	}

	/** Where a helper would be of use, the best side first. */
	private static List<Direction> sides(BlockState wanted) {
		Set<Direction> sides = new LinkedHashSet<>();
		for (Property<?> property : wanted.getProperties()) {
			if (wanted.getValue(property) instanceof Direction facing) {
				sides.add(facing);
				sides.add(facing.getOpposite());
			} else if (wanted.getValue(property) instanceof Direction.Axis axis) {
				for (Direction side : Direction.values()) if (side.getAxis() == axis) sides.add(side);
			}
		}
		sides.addAll(List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.DOWN, Direction.UP));
		return List.copyOf(sides);
	}

	/** Finds a place that only lacks a block to click against, and where to put one. */
	private boolean planHelp() {
		if (!config.helpers || !hands.has(this::isHelper)) return false;
		if (left() < leftBeforeHelp) helpedForNothing = 0;
		else if (!helped.isEmpty() && ++helpedForNothing > MOST_HELP_FOR_NOTHING) return false;
		leftBeforeHelp = left();
		int most = Math.min(LONGEST_HELP, hands.count(this::isHelper));
		for (BlockPos pos : open.stream().sorted(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(pos -> pos.distToCenterSqr(player().position()))).toList()) {
			if (next(pos) != Step.PLACE || refusals.getOrDefault(pos, 0) >= MOST_REFUSALS || !hands.has(itemFor(pos, Step.PLACE)) || !wanted(pos).canSurvive(client.level, pos)) continue;
			List<Direction> sides = sides(wanted(pos));
			for (int side = helped.getOrDefault(pos, 0); side < sides.size(); side++) {
				helped.put(pos, side + 1);
				List<BlockPos> way = helpTo(pos, pos.relative(sides.get(side)), most);
				if (way.isEmpty()) continue;
				helpers.addAll(way);
				open.addAll(way);
				given.remove(pos);
				tryAgainAt.clear();
				misses.clear();
				goal = null;
				return true;
			}
		}
		return false;
	}

	private boolean isFree(BlockPos pos) {
		return state(pos).canBeReplaced() && state(pos).getFluidState().isEmpty() && !isPlanned(pos);
	}

	/** The shortest row of blocks from something solid to the place beside another. */
	private List<BlockPos> helpTo(BlockPos pos, BlockPos beside, int most) {
		if (!isFree(beside)) return List.of();
		Map<BlockPos, BlockPos> cameFrom = new HashMap<>();
		cameFrom.put(beside, beside);
		List<BlockPos> edge = List.of(beside);
		for (int length = 1; length <= most && !edge.isEmpty(); length++) {
			List<BlockPos> further = new ArrayList<>();
			for (BlockPos end : edge) {
				if (hasNeighbor(end)) {
					// From the solid end on.
					List<BlockPos> way = new ArrayList<>(List.of(end));
					while (!way.getLast().equals(beside)) way.add(cameFrom.get(way.getLast()));
					return way;
				}
				for (Direction side : Direction.values()) {
					BlockPos next = end.relative(side);
					if (!next.equals(pos) && isFree(next) && cameFrom.putIfAbsent(next, end) == null) further.add(next);
				}
			}
			edge = further;
		}
		return List.of();
	}


	private void removeHelpers() {
		if (!removing) {
			removing = true;
			tryAgainAt.clear();
			goal = null;
			given.removeAll(helpers);
			for (BlockPos pos : helpers) {
				if (next(pos) == Step.WRONG) open.add(pos);
				else open.remove(pos);
			}
			return;
		}
		// All of them are gone.
		cleanUp.addAll(helpers);
		helpers.clear();
		removing = false;
	}

	private void cleanUp() {
		// What was dug out last needs a moment to drop.
		if (ticks - lastAction < DROP_TICKS) return;
		while (!cleanUp.isEmpty()) {
			if (pickup.collect(cleanUp.getLast(), CLEAN_UP_RANGE, Tower::isSpare)) return;
			cleanUp.removeLast();
		}
		goal = null;
		walker.reset();
	}

	// Climbing

	/** Starts to look for spots from where a pillar gets to one of the targets. */
	private boolean planTower(List<BlockPos> targets) {
		if (!config.towers || badTowers.size() >= MOST_BAD_TOWERS || hands.count(tower::isClimbable) == 0) return false;
		towerTargets = targets.subList(0, Math.min(TOWER_TARGETS, targets.size()));
		looked = 0;
		towers.clear();
		towerBase = null;
		phase = Phase.TOWER;
		return true;
	}

	private void findTowers(BlockPos pos, Terrain terrain) {
		Step next = next(pos);
		if (!isPossible(pos, next)) return;
		int most = Math.min(HIGHEST_TOWER, hands.count(tower::isClimbable));
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				if (x == 0 && z == 0) continue;
				BlockPos ground = pos.offset(x, 1, z);
				while (ground.getY() > pos.getY() - HIGHEST_TOWER - 3 && terrain.at(ground).kind() == Terrain.Kind.AIR) ground = ground.below();
				if (terrain.at(ground).kind() != Terrain.Kind.STAND || badTowers.contains(ground) || towers.containsKey(ground)) continue;
				Pillar best = null;
				for (int up = 1; up <= most && terrain.isFree(ground, ground.getY() + 0.1, ground.getY() + up + Terrain.HEIGHT); up++) {
					// Not where something still has to be built.
					if (isPlanned(ground.above(up - 1)) || isPlanned(ground.above(up + 1))) break;
					Stance stance = Stance.on(ground, ground.getY() + up);
					if (pos.distToCenterSqr(stance.eyes()) > 27 || !works(stance, pos, next)) continue;
					int open = openAround(stance.eyes());
					if (best == null || open > best.open()) best = new Pillar(up, open);
				}
				if (best != null) towers.put(ground, best);
			}
		}
	}

	/** How much could be done from these eyes. Every block placed holds the ones beside it. */
	private int openAround(Vec3 eyes) {
		Set<BlockPos> near = new HashSet<>();
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(eyes).offset(-REACH, -REACH, -REACH), BlockPos.containing(eyes).offset(REACH, REACH, REACH))) {
			if (open.contains(pos) && pos.distToCenterSqr(eyes) < 20 && isTurnedRight(pos, eyes)) near.add(pos.immutable());
		}
		Deque<BlockPos> next = new ArrayDeque<>(near.stream().filter(this::hasNeighbor).toList());
		near.removeAll(next);
		int found = 0;
		while (!next.isEmpty()) {
			BlockPos pos = next.poll();
			found++;
			for (Direction side : Direction.values()) if (near.remove(pos.relative(side))) next.add(pos.relative(side));
		}
		return found;
	}

	/** Stairs, chests and the like turn with the player: whether a look from these eyes turns them as planned. */
	private boolean isTurnedRight(BlockPos pos, Vec3 eyes) {
		if (helpers.contains(pos)) return true;
		BlockState wanted = wanted(pos);
		if (!wanted.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return true;
		double x = pos.getX() + 0.5 - eyes.x, z = pos.getZ() + 0.5 - eyes.z;
		Direction look = Math.abs(x) > Math.abs(z) ? x > 0 ? Direction.EAST : Direction.WEST : z > 0 ? Direction.SOUTH : Direction.NORTH;
		Direction facing = wanted.getValue(BlockStateProperties.HORIZONTAL_FACING);
		return wanted.getBlock() instanceof StairBlock ? look == facing : look.getAxis() == facing.getAxis();
	}

	private void climb() {
		if (towerBase == null) {
			long end = System.nanoTime() + NANOS_PER_TICK;
			Terrain terrain = new Terrain(client.level);
			while (looked < towerTargets.size() && System.nanoTime() < end) findTowers(towerTargets.get(looked++), terrain);
			if (looked < towerTargets.size()) return;
			if (goal == null) {
				int best = towers.values().stream().mapToInt(Pillar::open).max().orElse(0);
				if (best == 0) {
					given.addAll(towerTargets);
					stopClimbing();
					return;
				}
				enough = (best * 3 + 3) / 4;
				goal = Goal.any(towers.entrySet().stream().filter(tower -> tower.getValue().open() >= enough).map(Map.Entry::getKey).toList());
			}
			switch (walker.go(goal)) {
				case WALKING -> {}
				case STUCK -> {
					// No way there. Maybe to one of the others.
					towers.values().removeIf(tower -> tower.open() >= enough);
					goal = null;
				}
				case THERE -> towerBase = feet();
			}
			return;
		}
		switch (tower.up(tower::isClimbable, state -> false)) {
			case WORKING -> {}
			case DONE -> {
				if (++height >= (towers.containsKey(towerBase) ? towers.get(towerBase).height() : 1)) stopClimbing();
			}
			case FAILED -> {
				if (height == 0) badTowers.add(towerBase);
				stopClimbing();
			}
		}
	}

	private void stopClimbing() {
		phase = Phase.BUILD;
		goal = null;
		topAt = ticks;
		returning = false;
		notFromUp.clear();
		tryAgainAt.clear();
	}

	private void climbDown() {
		if (height == 0) {
			stopClimbing();
			return;
		}
		switch (tower.down()) {
			case WORKING -> {}
			case DONE -> height--;
			case FAILED -> fail("I can't get down safely from here, " + progress());
		}
	}

	// Materials

	/** What is still needed and not carried. */
	private Map<Item, Integer> missing() {
		Map<Item, Integer> missing = new LinkedHashMap<>();
		for (BlockPos pos : open) {
			if (pending.containsKey(pos) || helpers.contains(pos)) continue;
			BlockState wanted = wanted(pos);
			switch (next(pos)) {
				case PLACE -> {
					missing.merge(Likeness.item(wanted), Likeness.amount(wanted), Integer::sum);
					if (wanted.getBlock() instanceof FlowerPotBlock pot && !pot.getPotted().defaultBlockState().isAir()) missing.merge(pot.getPotted().asItem(), 1, Integer::sum);
				}
				case ADD -> missing.merge(Likeness.item(wanted), Math.max(1, Likeness.amount(wanted) - Likeness.amount(state(pos))), Integer::sum);
				case POT -> missing.merge(((FlowerPotBlock) wanted.getBlock()).getPotted().asItem(), 1, Integer::sum);
				default -> {}
			}
		}
		missing.remove(Items.AIR);
		// Dirt does for grass.
		Integer grass = missing.get(Items.GRASS_BLOCK);
		if (grass != null && hands.count(stack -> stack.is(Items.GRASS_BLOCK)) < grass) {
			missing.merge(Items.DIRT, grass - hands.count(stack -> stack.is(Items.GRASS_BLOCK)), Integer::sum);
			missing.remove(Items.GRASS_BLOCK);
		}
		missing.replaceAll((item, count) -> count - hands.count(stack -> stack.is(item)));
		missing.values().removeIf(count -> count <= 0);
		return missing;
	}

	private void fetch() {
		if (toVisit.isEmpty() || !taking && hands.freeSlots() <= 1) {
			chests.close();
			// Another round only helps if this one did.
			if (!gotSome) suppliesEmpty = true;
			phase = Phase.BUILD;
			goal = null;
			tryAgainAt.clear();
			return;
		}
		BlockPos chest = toVisit.getFirst();
		if (!chests.isBusy() && Sight.see(player().getEyePosition(), chest) == null) {
			if (chestGoal == null) {
				Terrain terrain = new Terrain(client.level);
				chestGoal = Goal.where(chest, REACH, feet -> Sight.see(Stance.on(feet, terrain.at(feet).floor()).eyes(), chest) != null);
			}
			if (walker.go(chestGoal) != Walker.State.WALKING) nextChest();
			return;
		}
		switch (chests.open(chest)) {
			case FAILED -> nextChest();
			case OPENING -> {}
			case OPEN -> take();
		}
	}

	private void take() {
		if (taking) {
			taking = false;
			chests.close();
			nextChest();
			return;
		}
		Map<Item, Integer> missing = missing();
		for (Slot slot : chests.contents()) {
			Integer need = missing.get(slot.getItem().getItem());
			if (need == null || need <= 0 || hands.freeSlots() <= 1) continue;
			if (!clicks.ready()) return;
			missing.put(slot.getItem().getItem(), need - slot.getItem().getCount());
			clicks.move(slot);
			gotSome = true;
		}
		taking = true;
		clicks.sync();
	}

	private void nextChest() {
		toVisit.removeFirst();
		chestGoal = null;
		walker.reset();
	}

	// The end

	private void finish() {
		// Walking through a door leaves it open, and others may have changed something.
		if (looks < MOST_LOOKS && kept.isEmpty() && look()) {
			looks++;
			return;
		}
		if (left() == 0 && helpers.isEmpty()) {
			done("all " + count(all, "block is", "blocks are") + " in place");
			return;
		}
		StringBuilder report = new StringBuilder((all - left()) + " of " + count(all, "block", "blocks") + " in place");
		Map<Item, Integer> missing = missing();
		if (!missing.isEmpty()) {
			report.append(". You still need ").append(missing.entrySet().stream().sorted(Map.Entry.<Item, Integer>comparingByValue().reversed()).limit(6)
					.map(entry -> entry.getValue() + " " + new ItemStack(entry.getKey()).getHoverName().getString()).collect(Collectors.joining(", ")));
			if (missing.size() > 6) report.append(" and ").append(missing.size() - 6).append(" more kinds");
		}
		for (BlockPos pos : open) if (next(pos) == Step.WRONG) wrong.add(pos);
		if (!wrong.isEmpty()) report.append(". ").append(count(wrong.size(), "place has", "places have")).append(" another block, the first at ").append(where(wrong));
		Set<BlockPos> unknown = open.stream().filter(pos -> Likeness.item(wanted(pos)) == Items.AIR).collect(Collectors.toSet());
		if (!unknown.isEmpty()) report.append(". ").append(count(unknown.size(), "block", "blocks")).append(" can only be placed by you, the first at ").append(where(unknown));
		Set<BlockPos> hidden = open.stream().filter(pos -> !wrong.contains(pos) && !unknown.contains(pos) && hands.has(itemFor(pos, next(pos)))).collect(Collectors.toSet());
		if (!hidden.isEmpty()) report.append(". I can't get to ").append(count(hidden.size(), "place", "places")).append(", the first at ").append(where(hidden));
		if (!kept.isEmpty()) report.append(". I could not take away ").append(count(kept.size(), "helper block", "helper blocks")).append(", the first at ").append(where(kept));
		done(report.toString());
	}

	private String where(Collection<BlockPos> places) {
		BlockPos pos = places.stream().min(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(place -> place.distToCenterSqr(player().position()))).orElseThrow();
		return pos.getX() + " " + pos.getY() + " " + pos.getZ();
	}
}
