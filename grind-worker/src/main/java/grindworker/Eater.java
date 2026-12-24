package grindworker;

import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Eats ordinary food when the player gets hungry. */
final class Eater {
	private static final int HUNGRY = 14;
	private static final int FULL = 20;
	private static final int TIMEOUT = 100;
	/** Too good to eat while working, or bad for the stomach. */
	private static final Set<Item> NOT_FOR_WORK = Set.of(Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.GOLDEN_CARROT, Items.CHORUS_FRUIT, Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.POISONOUS_POTATO,
			Items.PUFFERFISH, Items.SUSPICIOUS_STEW, Items.CHICKEN, Items.OMINOUS_BOTTLE, Items.HONEY_BOTTLE);

	private final Minecraft client = Minecraft.getInstance();
	private final Hands hands;
	private boolean eating;
	private int ticks;

	Eater(Hands hands) {
		this.hands = hands;
	}

	private static boolean isFood(ItemStack stack) {
		return stack.has(DataComponents.FOOD) && stack.has(DataComponents.CONSUMABLE) && !NOT_FOR_WORK.contains(stack.getItem());
	}

	boolean isEating() {
		return eating;
	}

	void stop() {
		if (eating && client.player != null && client.player.isUsingItem()) client.gameMode.releaseUsingItem(client.player);
		eating = false;
	}

	/** Whether there is something to eat and a reason to. */
	boolean isHungry() {
		LocalPlayer player = client.player;
		int food = player.getFoodData().getFoodLevel();
		return player.canEat(false) && (food <= HUNGRY || food < FULL - 2 && player.getHealth() < player.getMaxHealth() - 1) && hands.has(Eater::isFood);
	}

	/** Eats one thing. Call every tick while {@link #isEating} or {@link #isHungry}. */
	void tick() {
		LocalPlayer player = client.player;
		if (eating) {
			if (!player.isUsingItem() || ++ticks > TIMEOUT) stop();
			return;
		}
		int missing = FULL - player.getFoodData().getFoodLevel();
		// Wastes as little as possible.
		int food = hands.best(Eater::isFood, stack -> {
			FoodProperties properties = stack.get(DataComponents.FOOD);
			return properties.nutrition() + properties.saturation() - Math.max(0, properties.nutrition() - missing) * 3;
		});
		if (!hands.hold(food)) return;
		client.gameMode.useItem(player, InteractionHand.MAIN_HAND);
		eating = player.isUsingItem();
		ticks = 0;
	}
}
