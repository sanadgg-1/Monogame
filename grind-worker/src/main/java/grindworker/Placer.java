package grindworker;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Places blocks the way the game would: it asks the game what a click gives, and clicks where the result is right. */
public final class Placer {
	public enum State {
		PLACING, DONE,
		/** Nothing carried that fits. */
		NO_ITEM,
		/** Not possible from here. */
		CANT
	}

	/** A click that places a block. */
	record Aim(BlockPos pos, Vec3 spot, BlockHitResult hit, boolean sneak) {}

	/** Blocks that turn with the player need the server to know where the player looks. */
	private static final int STEADY_FOR_FACING = 2;
	private static final int MOST_TICKS = 80;
	private static final Map<Class<?>, Boolean> CLICKABLE = new HashMap<>();

	private final Minecraft client = Minecraft.getInstance();
	private final Body body;
	private final Hands hands;
	/** The place it works on. Every new one gets the full time. */
	private BlockPos target;
	private Aim aim;
	private int aimedFor;
	private int ticks;
	/** Spots that looked right but were not when the view was there. */
	private final Set<Vec3> refused = new HashSet<>();
	private final Miner miner;

	Placer(Body body, Hands hands, Miner miner) {
		this.miner = miner;
		this.body = body;
		this.hands = hands;
	}

	void reset() {
		target = null;
		aim = null;
		ticks = 0;
		refused.clear();
	}

	/** The click from here that makes this place good, or null. */
	Aim find(Stance stance, BlockPos pos, ItemStack stack, Predicate<BlockState> good) {
		if (!(stack.getItem() instanceof BlockItem)) return null;
		LocalPlayer player = client.player;
		BlockState there = player.level().getBlockState(pos);
		// More of the same goes into the same block, such as snow, candles or the other half of a slab.
		if (!there.canBeReplaced()) {
			return isEmptyish(there) ? null : findOn(stance, pos, pos, stack, good, List.of(Direction.values()));
		}
		for (Direction side : Direction.values()) {
			BlockPos beside = pos.relative(side);
			BlockState next = player.level().getBlockState(beside);
			if (isEmptyish(next)) continue;
			Aim found = findOn(stance, pos, beside, stack, good, List.of(side.getOpposite()));
			if (found != null) return found;
		}
		return null;
	}

	private static boolean isEmptyish(BlockState state) {
		return state.isAir() || state.canBeReplaced();
	}

	private Aim findOn(Stance stance, BlockPos pos, BlockPos clicked, ItemStack stack, Predicate<BlockState> good, List<Direction> sides) {
		boolean clickable = isClickable(player().level().getBlockState(clicked));
		// Sneaking keeps chests and buttons from opening, and single chests single. But more candles only go on a candle without it.
		boolean[] ways = clicked.equals(pos) ? new boolean[] {false} : clickable ? new boolean[] {true} : new boolean[] {false, true};
		for (boolean sneak : ways) {
			Stance standing = stance.sneaking(sneak);
			for (Direction side : sides) {
				for (Vec3 spot : Sight.spots(standing.eyes(), clicked, side)) {
					if (refused.contains(spot)) continue;
					BlockHitResult hit = Sight.toward(standing.eyes(), spot);
					if (hit == null || !hit.getBlockPos().equals(clicked) && !hit.getBlockPos().equals(pos)) continue;
					if (hit.getBlockPos().equals(clicked) && hit.getDirection() != side) continue;
					BlockState result = result(standing, pos, hit, stack);
					if (result != null && good.test(result)) return new Aim(pos, spot, hit, sneak);
				}
			}
		}
		return null;
	}

	/** What the game would put at this place after a click, or null when nothing. */
	private BlockState result(Stance stance, BlockPos pos, BlockHitResult hit, ItemStack stack) {
		return stance.pretend(player(), hit.getLocation(), () -> {
			BlockPlaceContext context = new BlockPlaceContext(player(), InteractionHand.MAIN_HAND, stack, hit);
			if (!context.canPlace()) return null;
			BlockItem item = (BlockItem) stack.getItem();
			context = item.updatePlacementContext(context);
			return context == null || !context.getClickedPos().equals(pos) ? null : item.getPlacementState(context);
		});
	}

	/** Call every tick until it is no longer placing. */
	public State place(BlockPos pos, Predicate<ItemStack> item, Predicate<BlockState> good) {
		int index = hands.find(item);
		if (index < 0) return State.NO_ITEM;
		LocalPlayer player = player();
		if (!pos.equals(target)) {
			reset();
			target = pos.immutable();
		}
		if (++ticks > MOST_TICKS) return State.CANT;
		if (aim == null || !aim.pos().equals(pos) || ++aimedFor > 30) {
			aim = find(Stance.now(player), pos, hands.get(index), good);
			aimedFor = 0;
			if (aim == null) return State.CANT;
		}
		if (aim.sneak()) body.sneak();
		body.look(aim.hit().getLocation());
		if (!hands.hold(index) || player.isShiftKeyDown() != aim.sneak()) return State.PLACING;
		BlockHitResult hit = Sight.crosshair();
		if (hit == null || body.steadyFor() < 1) return State.PLACING;
		BlockState result = result(Stance.now(player), pos, hit, player.getMainHandItem());
		if (result == null || !good.test(result)) {
			// Look for another spot, unless the view is still turning. In the first tick it has not even begun to.
			if (aimedFor > 0 && body.steadyFor() > 3) {
				refused.add(aim.spot());
				aim = null;
			}
			return State.PLACING;
		}
		if (body.steadyFor() < STEADY_FOR_FACING && hasFacing(result)) return State.PLACING;
		reset();
		if (!Walker.use(client, hit)) return State.CANT;
		miner.expectNew(pos);
		return State.DONE;
	}

	private static boolean hasFacing(BlockState state) {
		return state.getProperties().stream().anyMatch(property -> property.getName().equals("facing") || property == BlockStateProperties.ORIENTATION || property == BlockStateProperties.ROTATION_16);
	}

	/** Whether right-clicking a block does something, so that placing against it needs sneaking. */
	private static boolean isClickable(BlockState state) {
		return CLICKABLE.computeIfAbsent(state.getBlock().getClass(), type -> {
			for (Class<?> at = type; at != null && at != Block.class && at != BlockBehaviour.class; at = at.getSuperclass()) {
				if (Arrays.stream(at.getDeclaredMethods()).map(Method::getName).anyMatch(name -> name.equals("useWithoutItem") || name.equals("useItemOn"))) return true;
			}
			return false;
		});
	}

	private LocalPlayer player() {
		return client.player;
	}
}
