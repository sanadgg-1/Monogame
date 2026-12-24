package sanadianhud.feature;

import java.util.Comparator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Style;

/** Shows what is inside a shulker box when you point at it. */
public final class Preview extends Feature {
	private static final int COLUMNS = 9;
	private static final int SLOT = 18;
	private static final int EDGE = 3;
	private static final String TOTALS = "Totals";
	private static final int NO_COLOR = 0xFF8A5FA0;

	/** The things in a box, in their places. Empty places at the end are left out. */
	private record Inside(List<ItemStack> items, int color) implements TooltipComponent {}

	private final Option.Choice layout = choice("layout", "Layout", "Slots shows every slot as it is. Totals adds up what is the same", "Slots", "Slots", TOTALS);
	private final Option.Toggle ender = toggle("ender", "Ender chest", "Point at an ender chest to see what was in it when you last opened it, since you joined", true);
	private List<ItemStack> enderChest = List.of();

	Preview() {
		super("preview", "Shulker preview", "Point at a shulker box to see every slot inside it, instead of the first five items", true);
	}

	@Override
	void register() {
		ClientTooltipComponentCallback.EVENT.register(component -> component instanceof Inside inside ? new Picture(inside) : null);
		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> enderChest = List.of());
		ScreenEvents.AFTER_INIT.register((client, opened, width, height) -> {
			if (!(opened instanceof AbstractContainerScreen<?> screen) || !(screen.getTitle().getContents() instanceof TranslatableContents title) || !title.getKey().equals("container.enderchest")) return;
			// The items come a moment after the window, so they are looked at when it closes.
			ScreenEvents.remove(screen).register(closed -> enderChest = Containers.stored(screen).stream().map(Slot::getItem).map(ItemStack::copy).toList());
		});
	}

	/** The picture for the tooltip of an item, if there is something in it. */
	public Optional<TooltipComponent> picture(ItemStack stack) {
		if (!on || !client.isSameThread()) return Optional.empty();
		List<ItemStack> items = List.of();
		if (stack.has(DataComponents.CONTAINER)) items = stack.get(DataComponents.CONTAINER).itemCopies().toList();
		else if (ender.on() && stack.is(Items.ENDER_CHEST)) items = enderChest;
		if (items.stream().allMatch(ItemStack::isEmpty)) return Optional.empty();
		return Optional.of(new Inside(layout.is(TOTALS) ? totals(items) : items, color(stack)));
	}

	/** Whether the game's own list of five items is not needed. */
	public boolean replacesList() {
		return on && client.isSameThread();
	}

	private static int color(ItemStack stack) {
		if (!(stack.getItem() instanceof BlockItem item)) return NO_COLOR;
		if (!(item.getBlock() instanceof ShulkerBoxBlock box) || box.getColor() == null) return NO_COLOR;
		return 0xFF000000 | box.getColor().getTextureDiffuseColor();
	}

	private static List<ItemStack> totals(List<ItemStack> items) {
		Map<Integer, ItemStack> kinds = new LinkedHashMap<>();
		for (ItemStack stack : items) if (!stack.isEmpty()) kinds.merge(ItemStack.hashItemAndComponents(stack), stack.copy(), (all, more) -> all.copyWithCount(all.getCount() + more.getCount()));
		List<ItemStack> sorted = new ArrayList<>(kinds.values());
		sorted.sort(Comparator.comparingInt(ItemStack::getCount).reversed());
		return sorted;
	}

	private record Picture(Inside inside) implements ClientTooltipComponent {
		private int rows() {
			// A whole box keeps its shape. Only totals get smaller.
			return Math.max(1, Math.ceilDiv(inside.items.size(), COLUMNS));
		}

		private int columns() {
			return Math.min(COLUMNS, inside.items.size());
		}

		@Override
		public int getHeight(Font font) {
			return rows() * SLOT + 2 * EDGE + 2;
		}

		@Override
		public int getWidth(Font font) {
			return columns() * SLOT + 2 * EDGE;
		}

		@Override
		public boolean showTooltipWithItemInHand() {
			return true;
		}

		@Override
		public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor graphics) {
			Canvas canvas = new Canvas(graphics);
			int boxWidth = columns() * SLOT + 2 * EDGE;
			int boxHeight = rows() * SLOT + 2 * EDGE;
			canvas.round(x, y, boxWidth, boxHeight, 4, Colors.mix(Style.DEEP, inside.color, 0.22F));
			canvas.outline(x, y, boxWidth, boxHeight, 4, Math.max(1, Math.round(canvas.pixels() * 0.6F)), Colors.fade(inside.color, 0.9F));
			for (int i = 0; i < rows() * columns(); i++) {
				int slotX = x + EDGE + i % columns() * SLOT;
				int slotY = y + EDGE + i / columns() * SLOT;
				canvas.round(slotX + 0.5F, slotY + 0.5F, SLOT - 1, SLOT - 1, 2, 0x50000000);
				if (i >= inside.items.size() || inside.items.get(i).isEmpty()) continue;
				ItemStack stack = inside.items.get(i);
				graphics.item(stack, slotX + 1, slotY + 1);
				graphics.itemDecorations(font, stack, slotX + 1, slotY + 1);
			}
		}
	}
}
