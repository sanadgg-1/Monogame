package kitautopilot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import kittracker.Things;
import kittracker.plan.Gear;
import kittracker.plan.Thing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Takes the level 30 offer for one piece of gear after another. The table shows one enchantment of
 * every offer, so with different pieces it first looks for one whose hint a kit wants.
 */
final class Enchanter {
	private static final String NAME = "Auto Enchanter";
	private static final int GEAR_SLOT = 0;
	private static final int LAPIS_SLOT = 1;
	private static final int BEST_OFFER = 2;
	private static final int LAPIS = BEST_OFFER + 1;
	private static final int FULL_LEVEL = 30;
	private static final int TIMEOUT = 60;

	private enum Doing { CHOOSING, LOOKING, ENCHANTING }

	private final Config config;
	private final Clicks clicks;
	private boolean sneaking;
	private EnchantmentMenu menu;
	private EnchantmentMenu finished;
	private Doing doing = Doing.CHOOSING;
	/** Kinds of gear that may still have a better hint than the best so far. */
	private final List<String> toLookAt = new ArrayList<>();
	private String inTable;
	private String best;
	private int bestScore;
	private boolean decided;
	private int waited;
	private int enchanted;

	Enchanter(Config config, Clicks clicks) {
		this.config = config;
		this.clicks = clicks;
	}

	void clicked(boolean sneaking) {
		this.sneaking = sneaking;
	}

	boolean isWorking(LocalPlayer player) {
		return player.containerMenu instanceof EnchantmentMenu open && open != finished;
	}

	void stop() {
		menu = null;
		finished = null;
	}

	void tick(LocalPlayer player) {
		if (!(player.containerMenu instanceof EnchantmentMenu open) || open == finished) return;
		if (open != menu) {
			menu = open;
			doing = Doing.CHOOSING;
			decided = false;
			toLookAt.clear();
			enchanted = 0;
			if (!config.enchanter || sneaking || kinds().isEmpty()) finished = open;
			else clicks.sync();
			return;
		}
		if (!clicks.ready()) return;
		switch (doing) {
			case CHOOSING -> choose(player);
			case LOOKING -> look();
			case ENCHANTING -> takeOut(player);
		}
	}

	private void done(LocalPlayer player, String message) {
		finished = menu;
		KitAutopilot.say(NAME, enchanted == 0 ? message : enchanted + (enchanted == 1 ? " piece" : " pieces") + " enchanted" + (message.isEmpty() ? "" : ", " + message));
		for (int slot = 0; slot <= LAPIS_SLOT; slot++) if (menu.getSlot(slot).hasItem()) clicks.move(menu.getSlot(slot));
		if (enchanted > 0) player.closeContainer();
	}

	/** Puts the next piece in the table, or stops with the reason. */
	private void choose(LocalPlayer player) {
		List<String> kinds = kinds();
		if (kinds.isEmpty()) {
			done(player, "");
			return;
		}
		boolean free = player.hasInfiniteMaterials();
		if (player.experienceLevel < FULL_LEVEL && !free) {
			done(player, "needs level " + FULL_LEVEL + ", you have " + player.experienceLevel);
			return;
		}
		Slot lapis = menu.getSlot(LAPIS_SLOT);
		while (lapis.getItem().getCount() < LAPIS && !free) {
			Slot more = Slots.find(Slots.carried(menu), stack -> stack.is(Items.LAPIS_LAZULI));
			if (more == null) {
				done(player, "needs " + LAPIS + " lapis lazuli each");
				return;
			}
			clicks.move(more);
		}
		if (!decided && toLookAt.isEmpty()) {
			toLookAt.addAll(kinds);
			best = null;
			bestScore = -1;
		}
		inTable = decided ? best : toLookAt.removeFirst();
		Slot from = Slots.find(Slots.carried(menu), stack -> enchantable(stack) && id(stack).equals(inTable));
		if (from == null) {
			decided = false;
			return;
		}
		clicks.move(from);
		clicks.sync();
		doing = Doing.LOOKING;
		waited = 0;
	}

	private void look() {
		LocalPlayer player = Minecraft.getInstance().player;
		int cost = menu.costs[BEST_OFFER];
		if (cost <= 0 || menu.enchantClue[BEST_OFFER] < 0) {
			// The offers come just after the item.
			if (++waited > TIMEOUT) done(player, "this table has no level " + FULL_LEVEL + " offer. It needs 15 bookshelves around it");
			return;
		}
		if (cost < FULL_LEVEL) {
			done(player, "the best offer is level " + cost + ". The table needs 15 bookshelves around it");
			return;
		}
		int score = score();
		if (score > bestScore) {
			bestScore = score;
			best = inTable;
		}
		boolean last = toLookAt.isEmpty();
		if (decided || score == PERFECT || last && best.equals(inTable)) {
			Minecraft.getInstance().gameMode.handleInventoryButtonClick(menu.containerId, BEST_OFFER);
			clicks.sync();
			doing = Doing.ENCHANTING;
			waited = 0;
			return;
		}
		decided = last;
		clicks.move(menu.getSlot(GEAR_SLOT));
		clicks.sync();
		doing = Doing.CHOOSING;
	}

	private void takeOut(LocalPlayer player) {
		Slot slot = menu.getSlot(GEAR_SLOT);
		ItemStack made = slot.getItem();
		if (made.isEmpty() || Things.enchants(made).isEmpty()) {
			if (++waited > TIMEOUT) done(player, "the table refused the offer");
			return;
		}
		enchanted++;
		clicks.move(slot);
		if (slot.hasItem()) {
			done(player, "your inventory is full");
			return;
		}
		clicks.sync();
		decided = false;
		toLookAt.clear();
		doing = Doing.CHOOSING;
	}

	// Which gear

	private static String id(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	/** Every kind of gear to enchant that the player carries. */
	private List<String> kinds() {
		return Slots.with(Slots.carried(menu), this::enchantable).map(slot -> id(slot.getItem())).distinct().toList();
	}

	/** Clean diamond and netherite gear, anything a kit wants enchanted, and books if that is switched on. */
	private boolean enchantable(ItemStack stack) {
		if (!stack.isEnchantable() || stack.has(DataComponents.CUSTOM_NAME)) return false;
		if (stack.is(Items.BOOK)) return config.enchantBooks;
		String id = id(stack);
		return id.startsWith("minecraft:diamond_") || id.startsWith("minecraft:netherite_") || !wanted(id).isEmpty();
	}

	/** Enchanted gear in the kit of this kind, or of the netherite version. */
	private static List<Gear> wanted(String id) {
		List<Gear> found = new ArrayList<>();
		for (Thing thing : KitAutopilot.tracker().kit().contents().keySet()) {
			if (thing instanceof Gear gear && !gear.enchants().isEmpty() && (gear.item().equals(id) || gear.item().replace("netherite_", "diamond_").equals(id))) found.add(gear);
		}
		return found;
	}

	// The hint

	private static final int PERFECT = 2;

	/** 2 when the kit wants the hinted enchantment at this level, 1 when it wants a higher one, else 0. */
	private int score() {
		Holder<Enchantment> hint = Minecraft.getInstance().level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).asHolderIdMap().byId(menu.enchantClue[BEST_OFFER]);
		if (hint == null) return 0;
		int score = 0;
		for (Gear gear : wanted(inTable)) {
			for (Map.Entry<String, Integer> enchant : gear.enchants().entrySet()) {
				if (enchant.getKey().equals(hint.getRegisteredName())) score = Math.max(score, menu.levelClue[BEST_OFFER] >= enchant.getValue() ? PERFECT : 1);
			}
		}
		return score;
	}
}
