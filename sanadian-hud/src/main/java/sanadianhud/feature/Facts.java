package sanadianhud.feature;

import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import sanadianhud.Option;
import sanadianhud.Style;

/** More lines in the tooltip of an item. */
public final class Facts extends Feature {
	private static final int MAX_LEVEL = 0xFFD166;
	private static final int TOO_EXPENSIVE = 40;

	private final Option.Toggle uses = toggle("uses", "Uses left", "How long a tool or a piece of armor lasts", true);
	private final Option.Toggle anvil = toggle("anvil", "Anvil work", "How many levels an anvil adds because the item was worked on before. A step of 40 levels or more is too expensive", true);
	private final Option.Toggle food = toggle("food", "Food", "How much hunger and saturation it gives back", true);
	private final Option.Toggle best = toggle("best", "Highest level in gold", "An enchantment that can't get any higher is written in gold", true);

	Facts() {
		super("facts", "Item facts", "Uses left, anvil work, food and maximum enchantments in every item tooltip", true);
	}

	@Override
	void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> run(() -> add(stack, flag, lines)));
	}

	private void add(ItemStack stack, TooltipFlag flag, List<Component> lines) {
		if (stack.isEmpty()) return;
		if (best.on()) {
			gold(stack.getEnchantments(), lines);
			gold(stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY), lines);
		}
		// The advanced tooltips already say it.
		if (uses.on() && stack.isDamageableItem() && !flag.isAdvanced()) {
			int left = stack.getMaxDamage() - stack.getDamageValue();
			float part = (float) left / stack.getMaxDamage();
			lines.add(line(String.format(Locale.ROOT, "%,d of %,d uses left", left, stack.getMaxDamage()), part > 0.5F ? Style.GOOD : part > 0.15F ? Style.MEDIUM : Style.BAD));
		}
		int cost = stack.getOrDefault(DataComponents.REPAIR_COST, 0);
		if (anvil.on() && cost > 0) lines.add(line("Anvil: +" + cost + (cost == 1 ? " level" : " levels") + " from earlier work", cost >= TOO_EXPENSIVE - 1 ? Style.BAD : cost >= TOO_EXPENSIVE / 3 ? Style.MEDIUM : Style.DIM));
		FoodProperties eaten = stack.get(DataComponents.FOOD);
		if (food.on() && eaten != null) lines.add(line(eaten.nutrition() + " hunger, " + String.format(Locale.ROOT, "%.1f", eaten.saturation()) + " saturation", Style.DIM));
	}

	private static MutableComponent line(String text, int color) {
		return Component.literal(text).withStyle(style -> style.withColor(color & 0xFFFFFF));
	}

	private static void gold(ItemEnchantments enchantments, List<Component> lines) {
		for (var entry : enchantments.entrySet()) {
			Holder<Enchantment> enchantment = entry.getKey();
			int highest = enchantment.value().getMaxLevel();
			if (highest == 1 || entry.getIntValue() < highest) continue;
			int line = lines.indexOf(Enchantment.getFullname(enchantment, entry.getIntValue()));
			if (line >= 0) lines.set(line, Component.empty().append(Enchantment.getFullname(enchantment, entry.getIntValue()).copy().withStyle(style -> style.withColor(MAX_LEVEL))));
		}
	}
}
