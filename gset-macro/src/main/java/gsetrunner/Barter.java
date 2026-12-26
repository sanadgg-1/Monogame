package gsetrunner;

import gsetrunner.Sellers.Seller;
import java.util.List;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Does the same trade with one villager as often as it goes. When it is sold out the villager is opened once more, because
 * on some servers it has new stock right away, and only that shows it.
 */
final class Barter extends Visit {
	/**
	 * What to trade.
	 *
	 * @param dearest the most that one of what it gets may cost
	 * @param most how many trades to do
	 */
	record Deal(Item pays, Item gets, double dearest, int most) {}

	private static final int RESULT = 2;
	private static final int BAG = 36;
	/** So long nothing may come from the ground before it goes on without. Dropped things can't be picked up for two seconds. */
	private static final int WAIT_TICKS = 70;
	private static final int TRIES = 3;
	private static final double SAME = 1e-6;

	private final Deal deal;
	private int traded;
	private int paid;
	private int got;
	private int openings = 1;
	/** Trades since it was opened the last time. */
	private int tradedHere;
	private int failures;
	private int waited;
	private boolean soldOut;
	private boolean full;
	/** Why it is over, as soon as that is clear. */
	private String over;

	Barter(Seller seller, String doing, Deal deal) {
		super(seller.trader().id, seller.pos(), seller.who(), doing, 0);
		this.deal = deal;
	}

	@Override
	public String name() {
		return "Trade";
	}

	int traded() {
		return traded;
	}

	/** Whether the villager has nothing left of it, also after it was opened again. */
	boolean isSoldOut() {
		return soldOut;
	}

	/** Whether the bag had no room for more. */
	boolean isFull() {
		return full;
	}

	@Override
	boolean actsItself() {
		return true;
	}

	@Override
	Act act() {
		if (!clicks.ready()) return Act.BUSY;
		if (over != null || !(player().containerMenu instanceof MerchantMenu menu)) return Act.DONE;
		while (clicks.ready()) {
			int index = best(menu.getOffers());
			if (index < 0) return leave(menu, "asks for too much now, or does not trade it any more");
			MerchantOffer offer = menu.getOffers().get(index);
			if (traded >= deal.most()) return leave(menu, "");
			if (offer.isOutOfStock()) {
				if (tradedHere > 0) {
					tradedHere = 0;
					openings++;
					payBack(menu);
					return Act.AGAIN;
				}
				soldOut = true;
				return leave(menu, "sold out");
			}
			int cost = offer.getCostA().getCount();
			if (carried(menu) < cost) {
				if (isComing(true) && ++waited <= WAIT_TICKS) return Act.BUSY;
				full = !isComing(true) && isComing(false);
				return leave(menu, full ? "the bag is full" : "");
			}
			if (hands.anyLocked(this::pays)) return leave(menu, "would take " + deal.pays().getName(deal.pays().getDefaultInstance()).getString() + " that you locked. Unlock it");
			waited = 0;
			menu.setSelectionHint(index);
			menu.tryMoveItems(index);
			player().connection.send(new ServerboundSelectTradePacket(index));
			clicks.spend();
			int before = offer.getUses();
			Slot result = menu.getSlot(RESULT);
			if (result.hasItem()) {
				int able = Math.min(offer.getMaxUses() - offer.getUses(), menu.getSlot(0).getItem().getCount() / cost);
				int room = room(result.getItem()) / result.getItem().getCount();
				if (room == 0) {
					full = true;
					return leave(menu, "the bag is full");
				}
				if (able <= room && able <= deal.most() - traded) clicks.move(result);
				else once(menu, result);
			}
			int times = offer.getUses() - before;
			traded += times;
			tradedHere += times;
			paid += times * cost;
			got += times * offer.getResult().getCount();
			if (times > 0) {
				failures = 0;
				continue;
			}
			if (++failures >= TRIES) return leave(menu, "the trade does not go through");
			// Something in the bag is not what it looks like.
			clicks.sync();
			return Act.BUSY;
		}
		return Act.BUSY;
	}

	/** The cheapest trade of this kind, also when it is sold out, or -1. */
	private int best(List<MerchantOffer> offers) {
		int best = -1;
		double lowest = deal.dearest() + SAME;
		for (int i = 0; i < offers.size(); i++) {
			MerchantOffer offer = offers.get(i);
			if (!offer.getCostA().is(deal.pays()) || !offer.getCostB().isEmpty() || !offer.getResult().is(deal.gets())) continue;
			double price = (double) offer.getCostA().getCount() / offer.getResult().getCount();
			// One that is sold out only counts where nothing else is left.
			if (offer.isOutOfStock()) price += deal.dearest();
			if (best >= 0 && price >= lowest || !offer.isOutOfStock() && price > deal.dearest() + SAME) continue;
			best = i;
			lowest = price;
		}
		return best;
	}

	/** Trades one time only. */
	private void once(MerchantMenu menu, Slot result) {
		clicks.pick(result);
		for (int i = RESULT + 1; i < menu.slots.size() && !menu.getCarried().isEmpty(); i++) {
			Slot slot = menu.getSlot(i);
			boolean fits = !slot.hasItem() ? noStackHasRoom(menu.getCarried()) : ItemStack.isSameItemSameComponents(slot.getItem(), menu.getCarried()) && slot.getItem().getCount() < slot.getItem().getMaxStackSize();
			if (fits) clicks.pick(slot);
		}
	}

	private boolean noStackHasRoom(ItemStack like) {
		for (int i = 0; i < BAG; i++) {
			ItemStack stack = player().getInventory().getItem(i);
			if (ItemStack.isSameItemSameComponents(stack, like) && stack.getCount() < stack.getMaxStackSize()) return false;
		}
		return true;
	}

	/** How many of this fit in the bag. */
	private int room(ItemStack like) {
		int room = 0;
		for (int i = 0; i < BAG; i++) {
			ItemStack stack = player().getInventory().getItem(i);
			if (stack.isEmpty()) room += like.getMaxStackSize();
			else if (ItemStack.isSameItemSameComponents(stack, like)) room += stack.getMaxStackSize() - stack.getCount();
		}
		return room;
	}

	/** What can be paid with, also what lies in the trade already. */
	private int carried(MerchantMenu menu) {
		int count = hands.count(this::pays);
		return pays(menu.getSlot(0).getItem()) ? count + menu.getSlot(0).getItem().getCount() : count;
	}

	/** Named ones belong to somebody. */
	private boolean pays(ItemStack stack) {
		return stack.is(deal.pays()) && stack.getComponentsPatch().isEmpty();
	}

	/** Whether more to pay with lies at the player's feet. @param fits only what the bag has room for */
	private boolean isComing(boolean fits) {
		return !client.level.getEntitiesOfClass(ItemEntity.class, Pile.reach(player()), item -> pays(item.getItem()) && (!fits || room(item.getItem()) > 0)).isEmpty();
	}

	private void payBack(MerchantMenu menu) {
		for (int i = 0; i < RESULT; i++) if (menu.getSlot(i).hasItem()) clicks.move(menu.getSlot(i));
	}

	/** Asks the server what is really in the bag, and closes the trades after that. */
	private Act leave(MerchantMenu menu, String why) {
		over = why;
		payBack(menu);
		clicks.sync();
		return Act.BUSY;
	}

	@Override
	void finish() {
		String how = over == null || over.isEmpty() ? "" : ", " + over;
		if (traded == 0) {
			if (over != null && over.contains("go through")) fail("the trade with " + who + " does not go through");
			else done("nothing traded with " + who + how);
			return;
		}
		done("traded " + traded + " times with " + who + ": " + paid + " " + deal.pays().getName(deal.pays().getDefaultInstance()).getString() + " for " + got + " " + deal.gets().getName(deal.gets().getDefaultInstance()).getString()
				+ (openings > 1 ? ", opened " + openings + " times" : "") + how);
	}
}
