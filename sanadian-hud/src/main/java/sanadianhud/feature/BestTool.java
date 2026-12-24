package sanadianhud.feature;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;
import sanadianhud.Option;

/** Takes the fastest tool of the hotbar while you mine. */
public final class BestTool extends Feature {
	private final Option.Toggle back = toggle("back", "Switch back", "Takes what you held before when you stop mining", true);

	private final Saver saver;
	private int before = -1;
	private int chosen = -1;

	BestTool(Saver saver) {
		super("besttool", "Best tool", "Takes the fastest tool in your hotbar when you mine a block. Some servers don't allow it, so it starts switched off", false);
		this.saver = saver;
	}

	@Override
	void register() {
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
			if (level.isClientSide()) run(() -> choose(pos));
			return InteractionResult.PASS;
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.player == null || before < 0) return;
			if (client.options.keyAttack.isDown() && client.gui.screen() == null) return;
			// Not when the player picked another slot in the meantime.
			if (back.on() && client.player.getInventory().getSelectedSlot() == chosen) client.player.getInventory().setSelectedSlot(before);
			before = -1;
		});
	}

	private void choose(BlockPos pos) {
		if (client.player.hasInfiniteMaterials() || !client.options.keyAttack.isDown()) return;
		BlockState state = client.level.getBlockState(pos);
		if (state.isAir() || state.getDestroySpeed(client.level, pos) <= 0) return;
		Inventory inventory = client.player.getInventory();
		int selected = inventory.getSelectedSlot();
		int best = selected;
		float bestSpeed = speed(inventory.getItem(selected), state);
		for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
			float speed = speed(inventory.getItem(slot), state);
			if (speed > bestSpeed) {
				best = slot;
				bestSpeed = speed;
			}
		}
		if (best == selected) return;
		if (before < 0) before = selected;
		chosen = best;
		inventory.setSelectedSlot(best);
		// The server has to know before the block is hit.
		client.gameMode.ensureHasSentCarriedItem();
	}

	private float speed(ItemStack stack, BlockState state) {
		if (saver.isWorn(stack)) return 0;
		float speed = stack.getDestroySpeed(state);
		if (speed > 1) {
			Holder<Enchantment> efficiency = client.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY);
			int level = stack.getEnchantments().getLevel(efficiency);
			if (level > 0) speed += level * level + 1;
		}
		// Without the right tool nothing drops and it takes more than three times as long.
		return !state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state) ? speed : speed / 3.4F;
	}
}
