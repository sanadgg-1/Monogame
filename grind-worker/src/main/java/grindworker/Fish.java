package grindworker;

import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;

/** Casts a fishing rod where the player looks, and reels in when something bites. */
public final class Fish extends Job {
	private static final int CAST_AGAIN_AFTER = 20;
	/** The catch flies to the player for a moment. */
	private static final int LAND_TICKS = 60;
	private static final int NO_BITE_TICKS = 20 * 60;
	private static final int MOST_MISSES = 3;

	/** Wanted number of catches, or 0 for no end. */
	private final int wanted;
	private int caught;
	private int casts;
	private int misses;
	private int hookFor;
	private int pause = 1;
	/** Waits for the server to take the hook back. */
	private int reeling;

	public Fish(int wanted) {
		this.wanted = wanted;
	}

	@Override
	public String name() {
		return "Fish";
	}

	@Override
	public String progress() {
		return count(caught, "bite", "bites") + (wanted > 0 ? " of " + wanted : "");
	}

	private boolean isRod(ItemStack stack) {
		return stack.getItem() instanceof FishingRodItem && hands.isSound(stack);
	}

	private int rod() {
		return hands.best(this::isRod, stack -> Hands.level(stack, Enchantments.LUCK_OF_THE_SEA) + Hands.level(stack, Enchantments.LURE) + (isRod(player().getMainHandItem()) && stack == player().getMainHandItem() ? 0.5 : 0));
	}

	@Override
	protected String begin() {
		return rod() < 0 ? "you need a fishing rod that is not about to break" : null;
	}

	@Override
	protected boolean canPause() {
		return player().fishing == null;
	}

	@Override
	protected void tick() {
		FishingHook hook = player().fishing;
		if (hook != null && reeling > 0) {
			reeling--;
			return;
		}
		if (hook == null) {
			hookFor = 0;
			reeling = 0;
			if (--pause > 0) return;
			if (wanted > 0 && caught >= wanted) {
				done(count(caught, "bite", "bites") + " reeled in");
				return;
			}
			if (hands.freeSlots() == 0) {
				done(count(caught, "bite", "bites") + " reeled in, your bag is full");
				return;
			}
			int rod = rod();
			if (rod < 0) {
				done(count(caught, "bite", "bites") + " reeled in, no rod is left that is not about to break");
				return;
			}
			if (casts > caught + 2 * MOST_MISSES + misses) {
				fail("the line does not stay out");
				return;
			}
			if (!hands.hold(rod)) return;
			use();
			casts++;
			// Until the server has sent the hook.
			pause = CAST_AGAIN_AFTER * 2;
			return;
		}
		hookFor++;
		if (hook.biting) {
			reel();
			caught++;
			misses = 0;
			pause = CAST_AGAIN_AFTER;
		} else if (hookFor > LAND_TICKS && !isInWater(hook)) {
			// On land or in somebody's back.
			reel();
			pause = CAST_AGAIN_AFTER;
			if (++misses >= MOST_MISSES) fail("the hook does not land in water. Look at the water and start again");
		} else if (hookFor > NO_BITE_TICKS) {
			reel();
			misses++;
			pause = CAST_AGAIN_AFTER;
		}
	}

	private boolean isInWater(FishingHook hook) {
		return state(hook.blockPosition()).getFluidState().is(FluidTags.WATER) || state(hook.blockPosition().below()).getFluidState().is(FluidTags.WATER);
	}

	private void reel() {
		use();
		reeling = CAST_AGAIN_AFTER * 2;
	}

	private void use() {
		if (!(player().getMainHandItem().getItem() instanceof FishingRodItem)) return;
		client.gameMode.useItem(player(), InteractionHand.MAIN_HAND);
		player().swing(InteractionHand.MAIN_HAND, player().getMainHandItem().getInteractAnimation(), false);
	}

	@Override
	protected void end() {
		if (player() != null && player().fishing != null) use();
	}
}
