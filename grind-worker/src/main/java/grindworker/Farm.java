package grindworker;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Harvests what is ripe around, plants it again and picks everything up. */
public final class Farm extends Job {
	private static final int HEIGHT = 4;
	private static final int SCAN_TICKS = 20;
	private static final int ROLLS = 3;
	private static final Set<Item> CROPS = Set.of(Items.WHEAT, Items.WHEAT_SEEDS, Items.CARROT, Items.POTATO, Items.POISONOUS_POTATO, Items.BEETROOT, Items.BEETROOT_SEEDS, Items.NETHER_WART, Items.MELON_SLICE, Items.MELON, Items.PUMPKIN,
			Items.SUGAR_CANE, Items.TORCHFLOWER, Items.TORCHFLOWER_SEEDS);

	private final boolean keepsGoing;
	private BlockPos start;
	private final Set<BlockPos> ripe = new HashSet<>();
	/** Harvested spots, and what grew there. */
	private final Map<BlockPos, Item> toPlant = new HashMap<>();
	private final Set<BlockPos> unreachable = new HashSet<>();
	/** What can't be planted from the place where the player stands. */
	private final Map<BlockPos, BlockPos> hopeless = new HashMap<>();
	private Pickup pickup;
	/** Around everything that was harvested. */
	private AABB field;
	private BlockPos harvesting;
	private BlockPos target;
	private Goal goal;
	private int ticks;
	private int harvested;
	private int planted;
	private boolean waiting;

	/** @param keepsGoing whether to wait for the next harvest when everything is done */
	public Farm(boolean keepsGoing) {
		this.keepsGoing = keepsGoing;
	}

	@Override
	public String name() {
		return "Farm";
	}

	@Override
	public String progress() {
		return harvested + " harvested, " + planted + " planted" + (waiting ? ", waits for more to grow" : "");
	}

	/** Whether this is a plant ready for harvest. */
	private boolean isRipe(BlockPos pos, BlockState state) {
		if (state.getBlock() instanceof CropBlock crop) return crop.isMaxAge(state);
		if (state.is(Blocks.NETHER_WART)) return state.getValue(NetherWartBlock.AGE) == NetherWartBlock.MAX_AGE;
		if (state.is(Blocks.TORCHFLOWER)) return state(pos.below()).getBlock() instanceof FarmlandBlock;
		// The second one from the ground. What grows on it comes down by itself.
		if (state.is(Blocks.SUGAR_CANE)) return state(pos.below()).is(Blocks.SUGAR_CANE) && !state(pos.below(2)).is(Blocks.SUGAR_CANE);
		if (!state.is(Blocks.MELON) && !state.is(Blocks.PUMPKIN)) return false;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockState stem = state(pos.relative(side));
			if (stem.getBlock() instanceof AttachedStemBlock && stem.getValue(AttachedStemBlock.FACING) == side.getOpposite()) return true;
		}
		return false;
	}

	/** What to plant again, or null when it grows back by itself. */
	private static Item seed(BlockState state) {
		if (state.is(Blocks.TORCHFLOWER)) return Items.TORCHFLOWER_SEEDS;
		return state.getBlock() instanceof CropBlock || state.is(Blocks.NETHER_WART) ? state.getBlock().asItem() : null;
	}

	@Override
	protected String begin() {
		start = feet();
		pickup = new Pickup(walker, hands);
		scan();
		return ripe.isEmpty() && !keepsGoing ? "nothing is ripe within " + config.farmRange + " blocks" : null;
	}

	private void scan() {
		ripe.clear();
		int range = config.farmRange;
		for (BlockPos pos : BlockPos.betweenClosed(start.offset(-range, -HEIGHT, -range), start.offset(range, HEIGHT, range))) {
			BlockState state = state(pos);
			if (!state.isAir() && isRipe(pos, state) && !miner.isRefused(pos)) ripe.add(pos.immutable());
		}
	}

	@Override
	protected void tick() {
		if (++ticks % SCAN_TICKS == 0) scan();
		if (hands.freeSlots() == 0) {
			finish("your bag is full");
			return;
		}
		if (plant() || harvest() || pickup.collect(feet(), 7, Farm::isCrop) || walk() || sweep()) {
			waiting = false;
			return;
		}
		if (!keepsGoing) finish("");
		else waiting = true;
	}

	/** What dropped late or rolled away when the player was already further on. */
	private boolean sweep() {
		return field != null && pickup.collect(BlockPos.containing(field.getCenter()), new Vec3(field.getXsize() / 2 + ROLLS, HEIGHT, field.getZsize() / 2 + ROLLS), item -> isCrop(item.getItem()));
	}

	private static boolean isCrop(ItemStack stack) {
		return CROPS.contains(stack.getItem());
	}

	private void finish(String why) {
		done(progress() + (why.isEmpty() ? "" : ", " + why));
	}

	/** @return whether it is busy with that */
	private boolean plant() {
		toPlant.entrySet().removeIf(spot -> !state(spot.getKey()).isAir() || !isSoil(spot.getKey(), spot.getValue()));
		hopeless.values().removeIf(from -> !from.equals(feet()));
		BlockPos spot = nearest(toPlant.keySet().stream().filter(pos -> !hopeless.containsKey(pos)).collect(Collectors.toSet()));
		if (spot == null || harvesting != null) return false;
		Item seed = toPlant.get(spot);
		return switch (placer.place(spot, stack -> stack.is(seed), state -> true)) {
			case PLACING -> true;
			case DONE -> {
				planted++;
				toPlant.remove(spot);
				yield true;
			}
			// The seeds may still lie on the ground.
			case NO_ITEM -> false;
			case CANT -> {
				hopeless.put(spot, feet());
				yield false;
			}
		};
	}

	private boolean isSoil(BlockPos pos, Item seed) {
		BlockState soil = state(pos.below());
		return seed == Items.NETHER_WART ? soil.is(Blocks.SOUL_SAND) : soil.getBlock() instanceof FarmlandBlock;
	}

	private BlockPos nearest(Set<BlockPos> spots) {
		return spots.stream().filter(pos -> pos.distToCenterSqr(player().getEyePosition()) < 25 && Sight.see(player().getEyePosition(), pos) != null || state(pos).isAir() && pos.distToCenterSqr(player().getEyePosition()) < 18)
				.min(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player().getEyePosition()))).orElse(null);
	}

	private boolean harvest() {
		if (harvesting == null) {
			harvesting = nearest(ripe);
			if (harvesting == null) return false;
		}
		BlockState state = state(harvesting);
		Item seed = seed(state);
		// With the seed already in hand it goes straight back in.
		if (seed != null) hands.hold(stack -> stack.is(seed));
		boolean plants = seed != null;
		Miner.State result = isRipe(harvesting, state) ? miner.mine(harvesting) : Miner.State.HIDDEN;
		if (result == Miner.State.MINING) return true;
		if (result == Miner.State.DONE) {
			harvested++;
			AABB spot = new AABB(harvesting);
			field = field == null ? spot : field.minmax(spot);
			pickup.expect();
			if (plants) toPlant.put(harvesting, seed);
		}
		ripe.remove(harvesting);
		harvesting = null;
		return true;
	}

	/** Goes to the next plant, or to a spot that still has to be planted. */
	private boolean walk() {
		if (target == null || !ripe.contains(target) && !canPlant(target)) {
			Set<BlockPos> spots = new HashSet<>(ripe);
			toPlant.keySet().stream().filter(this::canPlant).forEach(spots::add);
			target = spots.stream().filter(pos -> !unreachable.contains(pos)).min(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player().position()))).orElse(null);
			if (target == null) return false;
			BlockPos spot = target;
			goal = Goal.where(spot, 3.5, feet -> {
				Terrain.Cell cell = new Terrain(client.level).at(feet);
				return state(spot).isAir() ? feet.distSqr(spot) <= 6 : Sight.see(Stance.on(feet, cell.floor()).eyes(), spot) != null;
			});
		}
		switch (walker.go(goal)) {
			case STUCK -> {
				unreachable.add(target);
				target = null;
			}
			case THERE -> {
				// It is here, but nothing could be done with it.
				unreachable.add(target);
				target = null;
			}
			case WALKING -> {}
		}
		return true;
	}

	private boolean canPlant(BlockPos pos) {
		Item seed = toPlant.get(pos);
		return seed != null && hands.has((ItemStack stack) -> stack.is(seed));
	}
}
