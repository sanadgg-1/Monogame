package kittracker.gui;

import java.util.Comparator;
import java.util.List;
import kittracker.Kit;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Sets the enchantments of one piece of gear in the kit. */
final class EnchantScreen extends TrackerScreen {
	private static final int ROW_HEIGHT = 18;

	private final Kit.Line line;
	private List<Holder<Enchantment>> options = List.of();

	EnchantScreen(Kit.Line line) {
		super("Enchantments");
		this.line = line;
	}

	@Override
	protected void init() {
		super.init();
		listTop = 54;
		options = tracker.registries().lookupOrThrow(Registries.ENCHANTMENT).listElements()
				.map(enchantment -> (Holder<Enchantment>) enchantment)
				.filter(enchantment -> enchantment.value().canEnchant(line.stack) && !enchantment.is(EnchantmentTags.CURSE))
				.sorted(Comparator.comparing(enchantment -> enchantment.value().description().getString())).toList();
		footer(button(0, 0, 0, "Done", null, () -> minecraft.gui.setScreen(new KitScreen())));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.item(line.stack, left, 30);
		graphics.text(font, line.stack.getHoverName(), left + 22, 35, WHITE);
		ItemEnchantments current = EnchantmentHelper.getEnchantmentsForCrafting(line.stack);
		list(graphics, options.size(), ROW_HEIGHT, mouseX, mouseY, (g, index, y, hovered) -> {
			Holder<Enchantment> enchantment = options.get(index);
			int level = current.getLevel(enchantment);
			int max = enchantment.value().getMaxLevel();
			Holder<Enchantment> conflict = conflict(enchantment, current);
			int right = left + panelWidth - 10;
			String name = enchantment.value().description().getString();
			text(g, conflict == null ? name : name + " (not with " + conflict.value().description().getString() + ")", left + 6, y + 5, panelWidth - 90,
					conflict != null ? GREY : level > 0 ? GREEN : WHITE);
			if (conflict != null) return;
			smallButton(g, right - 56, y + 3, "-", mouseX, mouseY, click -> set(enchantment, Math.max(0, level - 1)));
			g.centeredText(font, level + "/" + max, right - 28, y + 5, level > 0 ? WHITE : GREY);
			smallButton(g, right - 12, y + 3, "+", mouseX, mouseY, click -> set(enchantment, click.hasShiftDown() ? max : Math.min(max, level + 1)));
			// Clicking the name goes straight to the highest level, or back to none.
			zone(left, y, panelWidth - 80, ROW_HEIGHT, click -> set(enchantment, level == max ? 0 : max));
		});
	}

	private static Holder<Enchantment> conflict(Holder<Enchantment> enchantment, ItemEnchantments current) {
		return current.keySet().stream().filter(other -> !other.equals(enchantment) && !Enchantment.areCompatible(enchantment, other)).findFirst().orElse(null);
	}

	private void set(Holder<Enchantment> enchantment, int level) {
		ItemStack changed = line.stack.copy();
		EnchantmentHelper.updateEnchantments(changed, enchantments -> enchantments.set(enchantment, level));
		line.stack = changed;
		tracker.changed();
	}
}
