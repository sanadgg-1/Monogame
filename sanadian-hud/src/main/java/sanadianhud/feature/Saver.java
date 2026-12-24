package sanadianhud.feature;

import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import sanadianhud.Option;

/** Stops mining just before a tool breaks. */
public final class Saver extends Feature {
	private final Option.Slider keep = slider("keep", "Uses to keep", "It stops when this many uses are left", 1, 100, 10, "");
	private final Option.Toggle enchanted = toggle("enchanted", "Only enchanted tools", "Plain tools may break", true);

	Saver() {
		super("saver", "Tool saver", "Stops mining just before your tool breaks. Hitting players and mobs always works", true);
	}

	@Override
	void register() {
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> level.isClientSide() && test(() -> stops(player.getItemInHand(hand))) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	private boolean stops(ItemStack tool) {
		if (!isWorn(tool) || client.player.hasInfiniteMaterials()) return false;
		client.player.sendOverlayMessage(Component.empty().append(tool.getHoverName()).append(" is about to break. Repair it first"));
		return true;
	}

	/** Whether this tool should not be used any more. */
	boolean isWorn(ItemStack tool) {
		return on && tool.isDamageableItem() && tool.has(DataComponents.TOOL) && (tool.isEnchanted() || !enchanted.on()) && tool.getMaxDamage() - tool.getDamageValue() <= keep.value();
	}
}
