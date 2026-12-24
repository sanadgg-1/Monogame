package kittracker.gui;

import java.util.Map;
import kittracker.KitTracker;
import kittracker.Offer;
import kittracker.Things;
import kittracker.plan.Gear;
import kittracker.plan.Keys;
import kittracker.plan.Thing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** One trade as icons: what it costs, an arrow, and what comes out. */
final class TradeRow {
	private static final Identifier ARROW = Identifier.withDefaultNamespace("container/villager/trade_arrow");
	private static final Identifier ARROW_SOLD_OUT = Identifier.withDefaultNamespace("container/villager/trade_arrow_out_of_stock");
	static final int HEIGHT = 18;

	private TradeRow() {}

	static int width(Offer offer, boolean named) {
		String name = named ? name(offer.gives()) : "";
		return 18 + (offer.extra().isEmpty() ? 0 : 18) + 12 + 18 + (name.isEmpty() ? 0 : Minecraft.getInstance().font.width(name) + 2);
	}

	/** @param named whether to write out what an icon alone does not tell, such as the enchantment of a book */
	static void draw(GuiGraphicsExtractor graphics, Offer offer, int x, int y, boolean named, boolean soldOut, int color) {
		x = item(graphics, offer.cost(), x, y);
		if (!offer.extra().isEmpty()) x = item(graphics, offer.extra(), x, y);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, soldOut ? ARROW_SOLD_OUT : ARROW, x, y + 4, 10, 9);
		x = item(graphics, offer.gives(), x + 12, y);
		if (named) graphics.text(font(), name(offer.gives()), x + 2, y + 5, soldOut ? TrackerScreen.GREY : color);
	}

	private static int item(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y) {
		graphics.item(stack, x, y);
		graphics.itemDecorations(font(), stack, x, y);
		return x + 18;
	}

	private static Font font() {
		return Minecraft.getInstance().font;
	}

	/** Enchantments of books and gear, and names of potions. Everything else is clear from its icon. */
	static String name(ItemStack stack) {
		var registries = KitTracker.tracker().registries();
		return switch (Things.of(stack)) {
			case Gear gear when !gear.enchants().isEmpty() -> enchantments(gear.enchants());
			case Thing.Plain(String key) when stack.is(Items.ENCHANTED_BOOK) -> Things.readableBooks(key, registries);
			case Thing.Plain(String key) when !Keys.contents(key).isEmpty() -> Things.name(key, registries);
			default -> "";
		};
	}

	private static String enchantments(Map<String, Integer> enchants) {
		return Things.readableBooks(Keys.book(enchants), KitTracker.tracker().registries()).replace(" and ", ", ");
	}

	/** The trade in words, such as "5 Emerald and 1 Book for Mending". */
	static String text(Offer offer) {
		String cost = offer.cost().getCount() + " " + offer.cost().getHoverName().getString();
		if (!offer.extra().isEmpty()) cost += " and " + offer.extra().getCount() + " " + offer.extra().getHoverName().getString();
		String name = name(offer.gives());
		String gives = offer.gives().is(Items.ENCHANTED_BOOK) ? name : (offer.gives().getCount() > 1 ? offer.gives().getCount() + " " : "")
				+ offer.gives().getHoverName().getString() + (name.isEmpty() || name.startsWith(offer.gives().getHoverName().getString()) ? "" : " (" + name + ")");
		return cost + " for " + gives;
	}
}
