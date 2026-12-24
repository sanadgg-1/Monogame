package kittracker;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;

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

	private final Tracker tracker;
	private Villager clicked;
	private int clickedFor;
	private AbstractContainerMenu openMenu;
	private Villager open;
	private Villager closed;
	private int closedAt;
	private int ticks;
	private final Map<UUID, Integer> missing = new HashMap<>();

	TraderWatcher(Tracker tracker) {
		this.tracker = tracker;
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide()) expect(entity);
			return InteractionResult.PASS;
		});
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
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
		if (clicked != null && ++clickedFor > OPEN_TIMEOUT) clicked = null;
		if (++ticks % CHECK_INTERVAL == 0) checkTraders(client);
	}

	/** Saves the open villager, if any. */
	void finish() {
		if (open != null && openMenu instanceof MerchantMenu menu && !menu.getOffers().isEmpty()) {
			List<Offer> offers = menu.getOffers().stream().map(Offer::of).toList();
			tracker.traders().save(new Trader(open.getUUID(), open.level().dimension().identifier().toString(), open.blockPosition(),
					profession(open), menu.getTraderLevel(), offers, System.currentTimeMillis()));
		}
		if (open != null) {
			closed = open;
			closedAt = ticks;
		}
		open = null;
		openMenu = null;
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
