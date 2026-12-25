package kittracker;

import java.util.LinkedHashMap;
import java.util.Map;
import kittracker.plan.Deal;
import kittracker.plan.Gear;
import kittracker.plan.Keys;
import kittracker.plan.Price;
import kittracker.plan.Thing;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * One trade as the villager showed it.
 *
 * @param extra the second item it asks for, or an empty stack
 * @param price where the count of the first item comes from
 */
public record Offer(ItemStack cost, ItemStack extra, ItemStack gives, int uses, int maxUses, Price price) {
	public Offer {
		// Some servers have their own prices.
		if (price == null || price.now() != cost.getCount()) price = Price.fixed(cost.getCount());
	}

	public static Offer of(MerchantOffer offer) {
		ItemStack cost = offer.getCostA().copy();
		Price price = new Price(offer.getBaseCostA().getCount(), offer.getDemand(), offer.getPriceMultiplier(), offer.getSpecialPriceDiff(), cost.getMaxStackSize());
		return new Offer(cost, offer.getCostB().copy(), offer.getResult().copy(), offer.getUses(), offer.getMaxUses(), price);
	}

	/** What it asks for once the villager has restocked. */
	public Offer restocked() {
		Price next = price.afterRestock(uses, maxUses);
		return new Offer(cost.copyWithCount(next.now()), extra, gives, 0, maxUses, next);
	}

	public boolean soldOut() {
		return uses >= maxUses;
	}

	/** Whether it buys something from the player. */
	public boolean paysEmeralds() {
		return gives.is(Items.EMERALD);
	}

	/** For the planner, or null when no emeralds change hands. */
	Deal deal(String villager) {
		if (!paysEmeralds() && !cost.is(Items.EMERALD)) return null;
		Map<String, Double> inputs = new LinkedHashMap<>();
		inputs.put(key(cost), (double) cost.getCount());
		if (!extra.isEmpty()) inputs.merge(key(extra), (double) extra.getCount(), Double::sum);
		return new Deal(key(gives), gives.getCount(), inputs, villager, maxUses);
	}

	/** The planner's name for an item. Enchanted gear counts as the plain item, because a grindstone cleans it. */
	public static String key(ItemStack stack) {
		return switch (Things.of(stack)) {
			case Thing.Plain(String key) -> key;
			case Gear gear -> gear.isBook() ? Keys.book(gear.enchants()) : gear.item();
		};
	}
}
