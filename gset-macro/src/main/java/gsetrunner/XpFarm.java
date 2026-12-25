package gsetrunner;

import grindworker.Clicker;
import grindworker.Goal;
import grindworker.Hands;
import grindworker.Job;
import grindworker.Sight;
import grindworker.Walker;
import gsetrunner.mixin.LivingEntityAccessor;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Gets levels at a farm the player built. In an Infestation farm it presses the button once every three minutes, as
 * long as a potion lasts, and hits the silverfish. In any other mob farm it hits whatever hostile mob comes into reach.
 */
final class XpFarm extends Job {
	static final String NO_POTIONS = "the XP farm is out of Infestation potions";

	private static final int RANGE = 5;
	/** An Infestation potion lasts three minutes. The button stays alone that long, whatever happens. */
	private static final int POTION_TICKS = 20 * 60 * 3;
	/** A potion needs time to fly out and break. */
	private static final int SPLASH_TICKS = 100;
	private static final int MOST_WASTED = 2;
	private static final int FARM_RANGE = 12;
	/** When each button was pressed last, in game time. The player walks to the anvil and back meanwhile. */
	private static final Map<BlockPos, Long> PRESSED = new HashMap<>();
	private static final int QUIET_TICKS = 200;
	/** Two hits with the best sword leave a mob with more health than this alive. */
	private static final float SAFE_HEALTH = 40;
	private static final int MOST_IDLE_TICKS = 20 * 90;
	private static final double SWEEP_REACH = 3;
	private static final double NEAR = 1.5;
	private static final int MOST_STUCK = 40;
	private static final int CLEAR_RANGE = 7;
	private static final int MOST_CLEARING_TICKS = 200;
	private static final int SPARE_POTIONS = 9;

	private final Config.Place place;
	private final int goal;
	private final Goal spot;
	private BlockPos button;
	private BlockPos dispenser;
	private boolean ready;
	/** Whether the last press still has to show that it did something. */
	private boolean waitsForSplash;
	/** Presses in a row after which nothing was infested. */
	private int wasted;
	/** Whether there is a potion for the next press. */
	private boolean loaded;
	private int idle;
	private int lastXp = -1;
	private int gained;
	private int ticks;
	/** Whether there was something to hit in the last tick, and how often the way back was blocked. */
	private boolean fights;
	private int stuck;
	private int clearing;
	/** Whether something here gets at the player. */
	private boolean hurt;
	private float health;
	/** Ticks without a silverfish to hit. */
	private int quiet;
	/** Nothing hurts the infested mob, so the player has to. */
	private boolean helps;
	private boolean filling;
	private boolean put;

	/** @param goal the level to stop at */
	XpFarm(Config.Place place, int goal) {
		this.place = place;
		this.goal = goal;
		spot = Goal.near(place.pos(), 0);
	}

	@Override
	public String name() {
		return "XP farm";
	}

	@Override
	public String progress() {
		long left = button == null ? 0 : POTION_TICKS - sincePress();
		return "level " + player().experienceLevel + " of " + goal + (left <= 0 ? "" : ", next potion in " + left / 1200 + ":" + String.format("%02d", left / 20 % 60));
	}

	@Override
	protected boolean expectsDamage() {
		return true;
	}

	/** XP per second since the farming began, or 0 when it is too early to tell. */
	double rate() {
		return ticks < 100 ? 0 : gained * 20.0 / ticks;
	}

	@Override
	protected void tick() {
		if (filling) {
			fill();
			return;
		}
		boolean enough = player().experienceLevel >= goal;
		// Silverfish that can get at the player would follow.
		if (enough && (!ready || !hurt || ++clearing > MOST_CLEARING_TICKS || client.level.getEntitiesOfClass(Silverfish.class, player().getBoundingBox().inflate(CLEAR_RANGE), LivingEntity::isAlive).isEmpty())) {
			done("reached level " + player().experienceLevel);
			return;
		}
		if (!ready) {
			switch (walker.go(spot)) {
				case WALKING -> {}
				case STUCK -> fail("I can't get to the place you showed me at " + place.pos().toShortString());
				case THERE -> {
					ready = true;
					findSwitch();
				}
			}
			return;
		}
		// Silverfish push, and stand in the way back.
		boolean pushed = !feet().equals(place.pos());
		if (pushed && !(place.pos().closerThan(feet(), NEAR) && fights)) {
			if (walker.go(spot) != Walker.State.STUCK) return;
			walker.reset();
			if (++stuck > MOST_STUCK) fail("I can't stay at the place you showed me");
			return;
		}
		if (!pushed) stuck = 0;
		ticks++;
		int xp = kittracker.Tracker.xp(player());
		if (lastXp >= 0 && xp > lastXp) {
			gained += xp - lastXp;
			idle = 0;
		} else if ((button == null || isAnyInfested()) && ++idle > MOST_IDLE_TICKS) {
			fail("no XP came for " + MOST_IDLE_TICKS / 20 + " seconds");
			return;
		}
		lastXp = xp;

		if (health > player().getHealth()) hurt = true;
		health = player().getHealth();
		List<LivingEntity> near = inReach();
		// The mob itself can be behind a wall, with only the silverfish coming through.
		if (enough) near = near.stream().filter(Silverfish.class::isInstance).toList();
		boolean infested = enough || isAnyInfested();
		if (infested && !enough && ++quiet > QUIET_TICKS) helps = true;
		boolean ordinary = button == null && !infested;
		LivingEntity target = target(near, ordinary);
		boolean fish = target instanceof Silverfish;
		if (fish) quiet = 0;
		fights = target != null;
		if (button != null && !enough && !fish && press(infested)) return;
		if (target == null) {
			look();
			return;
		}
		if (!holdWeapon()) return;
		if (clicker.hit(target) == Clicker.State.HIDDEN) look();
	}

	/** Throws a potion when the last one is over. @return whether it is busy with that */
	private boolean press(boolean infested) {
		if (waitsForSplash) {
			if (infested) {
				waitsForSplash = false;
				wasted = 0;
			} else if (sincePress() > SPLASH_TICKS) {
				waitsForSplash = false;
				if (++wasted >= MOST_WASTED) fail("I pressed the button of the XP farm, but no mob got infested");
				else if (Sight.see(player().getEyePosition(), dispenser) == null) load();
				return true;
			}
			return false;
		}
		// Somebody else may have pressed it a while ago.
		if (infested) return false;
		if (!isAnyMob()) {
			fail("no mob is in the XP farm any more. Put a new one in, with a name tag so it stays");
			return true;
		}
		// While it waits it can already see to the next potion.
		if (!loaded) {
			load();
			return true;
		}
		if (sincePress() < POTION_TICKS) return false;
		if (clicker.click(button) == Clicker.State.CLICKED) {
			PRESSED.put(button, client.level.getGameTime());
			waitsForSplash = true;
			loaded = false;
		}
		return true;
	}

	private long sincePress() {
		long since = client.level.getGameTime() - PRESSED.getOrDefault(button, Long.MIN_VALUE / 2);
		// Less than nothing is another world.
		return since < 0 ? Long.MAX_VALUE : since;
	}

	private void look() {
		body.look(player().getEyePosition().add(Vec3.directionFromRotation(place.pitch(), place.yaw()).scale(4)));
	}

	// Mobs

	static boolean isInfested(LivingEntity mob) {
		return mob.getEntityData().get(LivingEntityAccessor.gsetrunner$swirls()).stream().anyMatch(swirl -> swirl.getType() == ParticleTypes.INFESTED);
	}

	private List<LivingEntity> inReach() {
		LocalPlayer player = player();
		return client.level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE), mob -> mob != player && mob.isAlive() && player.isWithinEntityInteractionRange(mob, 0));
	}

	/** Everything in the farm that could be infested, also behind walls. */
	private List<LivingEntity> around() {
		AABB middle = dispenser == null ? player().getBoundingBox() : new AABB(dispenser);
		return client.level.getEntitiesOfClass(LivingEntity.class, middle.inflate(FARM_RANGE), mob -> mob.isAlive() && !(mob instanceof Silverfish) && !(mob instanceof Player) && !(mob instanceof ArmorStand));
	}

	private boolean isAnyMob() {
		return around().stream().anyMatch(mob -> !(mob instanceof AbstractVillager) && !(mob instanceof OwnableEntity pet && pet.getOwnerReference() != null));
	}

	private boolean isAnyInfested() {
		return around().stream().anyMatch(XpFarm::isInfested);
	}

	/**
	 * Silverfish come first. The mob they come from is only hit when they don't come by themselves, and never when that
	 * could kill it. Anything else that is hostile is only hit in an ordinary mob farm.
	 */
	private LivingEntity target(List<LivingEntity> near, boolean ordinary) {
		LocalPlayer player = player();
		Vec3 eyes = player.getEyePosition();
		boolean sweeps = hands.get(weapon()).is(ItemTags.SWORDS);
		return near.stream().filter(mob -> !isFriend(mob) && (mob instanceof Silverfish || (isInfested(mob) ? helps && mob.getHealth() > SAFE_HEALTH : ordinary && mob instanceof Enemy)) && Sight.see(eyes, mob) != null && !(sweeps && sweepsFriend(mob)))
				.min(Comparator.comparingInt((LivingEntity mob) -> mob instanceof Silverfish ? 0 : 1).thenComparingDouble(player::distanceToSqr)).orElse(null);
	}

	private static boolean isFriend(Entity mob) {
		return mob instanceof Player || mob instanceof AbstractVillager || mob instanceof ArmorStand || mob instanceof OwnableEntity pet && pet.getOwnerReference() != null || mob.hasCustomName() && !(mob instanceof Enemy);
	}

	/** A sword also hits what stands next to its target. */
	private boolean sweepsFriend(LivingEntity target) {
		return !client.level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(1, 0.25, 1), mob -> mob != player() && mob != target && isFriend(mob) && mob.distanceTo(player()) < SWEEP_REACH + 1).isEmpty();
	}

	// Weapon

	/** The strongest sword, or axe without one, but gear for the kit only when there is nothing else. Mending would eat the XP, so it only counts when there is no other. */
	private int weapon() {
		return hands.best(stack -> (stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES)) && hands.isSound(stack), stack ->
				(Hands.isSpared(stack) ? 0 : 200) + (stack.is(ItemTags.SWORDS) ? 100 : 0) + (stack.isDamaged() && Hands.level(stack, Enchantments.MENDING) > 0 ? 0 : 50) + tier(stack) + Hands.level(stack, Enchantments.SWEEPING_EDGE) * 2 + Hands.level(stack, Enchantments.SHARPNESS));
	}

	private static double tier(ItemStack stack) {
		return Math.min(10, stack.getMaxDamage() / 200.0);
	}

	private boolean holdWeapon() {
		int index = weapon();
		return index < 0 || hands.hold(index);
	}

	// Potions

	/** The button that is closest to a dispenser. Others have nothing to do with potions. */
	private void findSwitch() {
		Vec3 eyes = player().getEyePosition();
		double best = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(feet().offset(-RANGE, -RANGE, -RANGE), feet().offset(RANGE, RANGE, RANGE))) {
			if (state(pos).is(BlockTags.BUTTONS) && Sight.see(eyes, pos) != null) {
				BlockPos nearest = nearestDispenser(pos);
				if (nearest == null || nearest.distSqr(pos) >= best) continue;
				double distance = nearest.distSqr(pos);
				best = distance;
				button = pos.immutable();
				dispenser = nearest;
			}
		}
	}

	private BlockPos nearestDispenser(BlockPos from) {
		BlockPos best = null;
		for (BlockPos pos : BlockPos.betweenClosed(from.offset(-8, -8, -8), from.offset(8, 8, 8))) {
			if (state(pos).is(Blocks.DISPENSER) && (best == null || pos.distSqr(from) < best.distSqr(from))) best = pos.immutable();
		}
		return best;
	}

	private static boolean isPotion(ItemStack stack) {
		return Goods.key(stack).equals(Run.INFESTATION);
	}

	/** Looks whether the dispenser has a potion for the next press, and puts some in if not. */
	private void load() {
		if (Sight.see(player().getEyePosition(), dispenser) != null) {
			filling = true;
			put = false;
		} else if (wasted > 0) {
			fail(hands.has(XpFarm::isPotion) ? "the dispenser of the XP farm is empty, and too far from the place you showed me to fill it" : NO_POTIONS);
		} else {
			// It has to be right then.
			loaded = true;
		}
	}

	private void fill() {
		switch (chests.open(dispenser)) {
			case OPENING -> {}
			case FAILED -> fail("the dispenser of the XP farm does not open");
			case OPEN -> {
				boolean full = chests.contents().stream().anyMatch(slot -> isPotion(slot.getItem()));
				if (!full && !put) {
					int moved = 0;
					for (Slot slot : chests.carried()) {
						if (moved >= SPARE_POTIONS || !isPotion(slot.getItem())) continue;
						if (!clicks.ready()) return;
						moved += slot.getItem().getCount();
						clicks.move(slot);
					}
					put = true;
					clicks.sync();
					return;
				}
				chests.close();
				filling = false;
				if (full) loaded = true;
				else fail(hands.has(XpFarm::isPotion) ? "the dispenser of the XP farm has no room for potions" : NO_POTIONS);
			}
		}
	}
}
