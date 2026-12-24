package grindbrain;

import grindbrain.link.Links;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** What Claude hears about the player's situation. No names of players or servers, and nothing the player could not see. */
final class Surroundings {
	private static final int DAY = 24_000;

	private Surroundings() {}

	/** Short, because it goes with every question. */
	static String now(Minecraft client, Links links) {
		LocalPlayer player = client.player;
		BlockPos pos = player.blockPosition();
		String job = links.jobs == null ? "Grind Worker is not installed" : links.jobs.isBusy() ? links.jobs.status() : "nothing is running";
		return "Position " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " in " + client.level.dimension().identifier().getPath() + ". Job: " + job + ".";
	}

	static String full(Minecraft client) {
		LocalPlayer player = client.player;
		ClientLevel level = client.level;
		long time = Math.floorMod(level.getOverworldClockTime(), (long) DAY);
		String clock = String.format("%02d:%02d", (time / 1000 + 6) % 24, time % 1000 * 60 / 1000);
		StringBuilder text = new StringBuilder();
		text.append("Biome: ").append(level.getBiome(player.blockPosition()).unwrapKey().map(key -> key.identifier().getPath()).orElse("unknown"));
		text.append("\nTime: ").append(clock).append(level.isThundering() ? ", thunder" : level.isRaining() ? ", rain" : ", clear");
		text.append("\nHealth ").append(Math.round(player.getHealth())).append(" of ").append(Math.round(player.getMaxHealth())).append(", food ").append(player.getFoodData().getFoodLevel()).append(" of 20, level ").append(player.experienceLevel);
		text.append("\nWearing and holding: ").append(List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND).stream().map(player::getItemBySlot).filter(stack -> !stack.isEmpty()).map(Surroundings::text).collect(Collectors.joining(", ")));
		Map<String, Integer> bag = new LinkedHashMap<>();
		int free = 0;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			if (stack.isEmpty()) free++;
			else bag.merge(stack.getItemName().getString(), stack.getCount(), Integer::sum);
		}
		text.append("\nBag: ").append(bag.entrySet().stream().map(kind -> kind.getValue() + " " + kind.getKey()).collect(Collectors.joining(", "))).append(". ").append(free).append(" free slots");
		return text.toString();
	}

	private static String text(ItemStack stack) {
		return stack.getItemName().getString() + (stack.isDamageableItem() ? " (" + (stack.getMaxDamage() - stack.getDamageValue()) + " of " + stack.getMaxDamage() + " uses left)" : "");
	}
}
