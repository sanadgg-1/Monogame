package kittracker;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kittracker.plan.Restock;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;

/** Records what villagers offer as the player opens them, and notices when one is gone. */
final class TraderWatcher {
	/** How long the server may take to open a clicked villager, in ticks. */
	private static final int OPEN_TIMEOUT = 60;
	private static final int CHECK_INTERVAL = 20;
	/** Every server shows villagers this close. */
	private static final double SURELY_VISIBLE = 12;
	/** Villagers can show up a few seconds after the ground they stand on. */
	private static final int CHECKS_UNTIL_GONE = 6;
	private static final int MOVED_BLOCKS = 2;
	/** The game never lets a villager restock three times within this many ticks. */
	private static final int QUICK_RESTOCKS = 3;
	private static final int QUICK_TICKS = 2_000;

	private final Tracker tracker;
	private Villager clicked;
	private int clickedFor;
	private AbstractContainerMenu openMenu;
	private Villager open;
	/** How the open villager's trades have restocked. Worked out before anything is traded. */
	private Restock restock;
	private Villager closed;
	private int closedAt;
	private int ticks;
	private final Map<UUID, Integer> missing = new HashMap<>();
	/** When each villager was last seen with fresh stock, in game time. */
	private final Map<UUID, Deque<Long>> fresh = new HashMap<>();

	TraderWatcher(Tracker tracker) {
		this.tracker = tracker;
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide()) expect(entity);
			return InteractionResult.PASS;
		});
		KitTracker.beforeOthers(this::tick);
	}

	/** Says whose trades are about to open. */
	void expect(Entity entity) {
		clicked = entity instanceof Villager villager ? villager : null;
		clickedFor = 0;
	}

	private void tick(Minecraft client) {
		if (client.player == null || tracker.traders() == null) return;
		if (client.player.containerMenu != openMenu) {
			finish();
			openMenu = client.player.containerMenu;
			if (openMenu instanceof MerchantMenu) {
				// Another mod may open the same villager again without a click.
				open = clicked != null ? clicked : closedAt + OPEN_TIMEOUT > ticks ? closed : null;
				clicked = null;
				if (open != null) tracker.highlights().found(open);
			}
		}
		if (open != null && restock == null && openMenu instanceof MerchantMenu menu && !menu.getOffers().isEmpty()) {
			restock = lookAtStock(tracker.traders().get(open.getUUID()), menu);
			// The plan can count on these trades right away.
			save(menu);
		}
		if (clicked != null && ++clickedFor > OPEN_TIMEOUT) clicked = null;
		if (++ticks % CHECK_INTERVAL == 0) checkTraders(client);
	}

	/** Compares the trades with what they were when the player closed them the last time. */
	private Restock lookAtStock(Trader before, MerchantMenu menu) {
		Restock.Time now = GameTime.now();
		if (before == null) return new Restock(now.game(), now.day(), now.dayTick(), 0);
		boolean restocked = false;
		boolean stillSoldOut = false;
		boolean neverRestocks = false;
		for (int i = 0; i < Math.min(before.offers.size(), menu.getOffers().size()); i++) {
			Offer old = before.offers.get(i);
			Offer offer = Offer.of(menu.getOffers().get(i));
			if (!ItemStack.isSameItemSameComponents(old.gives(), offer.gives())) continue;
			restocked |= offer.uses() < old.uses();
			stillSoldOut |= offer.soldOut();
			neverRestocks |= offer.soldOut() && old.soldOut() && old.maxUses() > 0;
		}
		if (restocked) noteFresh(before.id, now.game());
		else if (neverRestocks) tracker.traders().setEndless(false);
		int times = before.restock.timesBy(now);
		if (restocked) return new Restock(now.game(), now.day(), now.dayTick(), times + 1);
		if (!stillSoldOut) return new Restock(now.game(), now.day(), now.dayTick(), times);
		// It should be back by now. So it had restocked more often than the player saw, or cannot get to its workstation.
		return before.restocksIn() > 0 ? before.restock : new Restock(before.restock.soldOutAt(), before.restock.day(), before.restock.dayTick(), before.restock.times() + 1);
	}

	/** Notices servers on which villagers restock at once. */
	private void noteFresh(UUID id, long now) {
		Deque<Long> times = fresh.computeIfAbsent(id, any -> new ArrayDeque<>());
		times.add(now);
		while (times.size() > QUICK_RESTOCKS) times.remove();
		if (times.size() == QUICK_RESTOCKS && now >= times.peek() && now - times.peek() < QUICK_TICKS) tracker.traders().setEndless(true);
	}

	/** Saves the open villager, if any. */
	void finish() {
		if (open != null && restock != null && openMenu instanceof MerchantMenu menu) save(menu);
		if (open != null) {
			closed = open;
			closedAt = ticks;
		}
		open = null;
		restock = null;
		openMenu = null;
	}

	private void save(MerchantMenu menu) {
		List<Offer> offers = menu.getOffers().stream().map(Offer::of).toList();
		tracker.traders().save(new Trader(open.getUUID(), open.level().dimension().identifier().toString(), open.blockPosition(),
				profession(open), menu.getTraderLevel(), offers, System.currentTimeMillis(), restock));
	}

	private static String profession(Villager villager) {
		return villager.getVillagerData().profession().getRegisteredName();
	}

	private void checkTraders(Minecraft client) {
		Map<UUID, Villager> visible = new HashMap<>();
		for (Entity entity : client.level.entitiesForRendering()) if (entity instanceof Villager villager) visible.put(villager.getUUID(), villager);
		String dimension = client.level.dimension().identifier().toString();
		for (Trader trader : List.copyOf(tracker.traders().all())) {
			Villager villager = visible.get(trader.id);
			if (villager != null) {
				missing.remove(trader.id);
				// Without its workstation it loses its trades, unless it was traded with.
				if (!profession(villager).equals(trader.profession)) {
					tracker.traders().forget(trader);
				} else if (!trader.pos.closerThan(villager.blockPosition(), MOVED_BLOCKS)) {
					trader.pos = villager.blockPosition();
					tracker.traders().save(trader);
				}
			} else if (trader.dimension.equals(dimension) && trader.pos.closerToCenterThan(client.player.position(), SURELY_VISIBLE)) {
				if (missing.merge(trader.id, 1, Integer::sum) >= CHECKS_UNTIL_GONE) {
					missing.remove(trader.id);
					tracker.traders().forget(trader);
				}
			} else {
				missing.remove(trader.id);
			}
		}
	}
}
