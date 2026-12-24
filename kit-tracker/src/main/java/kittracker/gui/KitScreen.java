package kittracker.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import kittracker.Highlights;
import kittracker.Kit;
import kittracker.Settings;
import kittracker.Things;
import kittracker.plan.Gear;
import kittracker.plan.KitPlan;
import kittracker.plan.Thing;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** What is in the kit, how many kits are wanted, and how many are done. */
public final class KitScreen extends TrackerScreen {
	private static final int ROW_HEIGHT = 22;
	private static final int MAX_KITS = 9999;
	private static final int WHERE_LINES = 8;

	private EditBox wanted;

	public KitScreen() {
		super("Kit");
	}

	@Override
	protected void init() {
		super.init();
		listTop = 66;
		Settings settings = tracker.settings();
		Kit kit = tracker.kit();

		int x = left;
		button(x, 28, 14, "<", "Previous kit", () -> show(settings.current - 1)).active = settings.kits.size() > 1;
		int nameWidth = Math.min(110, panelWidth - 250);
		EditBox name = addRenderableWidget(new EditBox(font, x + 16, 28, nameWidth, 18, Component.literal("Kit name")));
		name.setMaxLength(40);
		name.setValue(kit.name);
		name.setResponder(text -> {
			kit.name = text;
			tracker.changed();
		});
		x += 18 + nameWidth;
		button(x, 28, 14, ">", "Next kit", () -> show(settings.current + 1)).active = settings.kits.size() > 1;
		button(x + 18, 28, 32, "New", "Start another kit", () -> {
			settings.kits.add(new Kit("Kit " + (settings.kits.size() + 1)));
			show(settings.kits.size() - 1);
		});
		button(x + 52, 28, 42, "Delete", "Hold Shift and click to delete this kit", () -> {
			if (!minecraft.hasShiftDown()) return;
			settings.kits.remove(settings.current);
			if (settings.kits.isEmpty()) settings.kits.add(new Kit("My kit"));
			show(settings.current - 1);
		});

		int right = left + panelWidth;
		button(right - 14, 28, 14, "+", "One more. Hold Shift for 10.", () -> setWanted(kit.wanted + step()));
		wanted = addRenderableWidget(new EditBox(font, right - 48, 28, 32, 18, Component.literal("Kits wanted")));
		wanted.setMaxLength(4);
		wanted.setValue(String.valueOf(kit.wanted));
		wanted.setResponder(text -> {
			if (text.matches("[1-9][0-9]*")) {
				kit.wanted = Integer.parseInt(text);
				tracker.changed();
			}
		});
		button(right - 64, 28, 14, "-", "One less. Hold Shift for 10.", () -> setWanted(kit.wanted - step()));

		Button heldShulker = button(0, 0, 0, "Copy held shulker", "Hold a packed shulker box to add everything in it, plus the box",
				() -> copy(Stream.of(minecraft.player.getMainHandItem())));
		heldShulker.active = Things.inside(minecraft.player.getMainHandItem()).findAny().isPresent();
		footer(button(0, 0, 0, "Add items", "Search for anything, or add a god set", () -> minecraft.gui.setScreen(new PickItemScreen())),
				button(0, 0, 0, "Copy my inventory", "Add everything you carry and wear to this kit", () -> copy(carried())),
				heldShulker, button(0, 0, 0, "Share", "Send this kit as a code, add a friend's kit, or add a schematic", () -> minecraft.gui.setScreen(new ShareScreen())));
	}

	private int step() {
		return minecraft.hasShiftDown() ? 10 : 1;
	}

	private void show(int index) {
		tracker.settings().current = Math.floorMod(index, tracker.settings().kits.size());
		tracker.changed();
		scrollToTop();
		rebuildWidgets();
	}

	private void setWanted(int count) {
		wanted.setValue(String.valueOf(Math.clamp(count, 1, MAX_KITS)));
		tracker.refresh();
	}

	private Stream<ItemStack> carried() {
		Inventory inventory = minecraft.player.getInventory();
		return Stream.concat(inventory.getNonEquipmentItems().stream(),
				Stream.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND).map(minecraft.player::getItemBySlot));
	}

	private void copy(Stream<ItemStack> stacks) {
		tracker.kit().addAll(stacks);
		tracker.changed();
		tracker.refresh();
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		Kit kit = tracker.kit();
		KitPlan plan = tracker.plan();
		rightText(graphics, "Kits:", left + panelWidth - 67, 33, GREY);
		if (kit.lines.isEmpty()) {
			message(graphics, "This kit is empty.", "Add items below, or copy a kit you already have.");
			return;
		}

		String summary = plan.complete() + " of " + kit.wanted + (kit.wanted == 1 ? " kit" : " kits") + " ready"
				+ (tracker.packed() > 0 ? ", " + tracker.packed() + " packed in boxes" : "");
		graphics.text(font, summary, left, 52, plan.complete() >= kit.wanted ? GREEN : WHITE);
		double have = plan.lines().values().stream().mapToDouble(line -> (double) line.have() / line.need()).average().orElse(0);
		rightText(graphics, (int) Math.floor(have * 100) + "% of items", left + panelWidth, 52, GREY);

		List<Kit.Line> lines = List.copyOf(kit.lines);
		list(graphics, lines.size(), ROW_HEIGHT, mouseX, mouseY, (g, index, y, hovered) -> row(g, lines.get(index), y, hovered, mouseX, mouseY));
	}

	private void row(GuiGraphicsExtractor graphics, Kit.Line line, int y, boolean hovered, int mouseX, int mouseY) {
		KitPlan.Line progress = tracker.plan().lines().get(line.thing());
		if (progress == null) return;
		int right = left + panelWidth - 8;
		int countX = right - 150;
		graphics.item(line.stack, left + 3, y + 2);
		int enchants = line.thing() instanceof Gear gear ? gear.enchants().size() : 0;
		text(graphics, title(line.stack), left + 24, y + (enchants > 0 ? 2 : 6), countX - left - 30, WHITE);
		if (enchants > 0) graphics.text(font, Text.count(enchants, "enchantment"), left + 24, y + 12, GREY);

		if (hovered && mouseX < countX) tooltip(details(line, progress));
		zone(left, y, countX - left, ROW_HEIGHT, click -> {
			if (isRightClick(click)) lightUp(title(line.stack), stack -> isOneOf(stack, line.thing()), offer -> false);
			else if (line.thing() instanceof Gear gear && !gear.isBook()) minecraft.gui.setScreen(new EnchantScreen(line));
		});

		smallButton(graphics, countX, y + 4, "-", mouseX, mouseY, click -> change(line, -step()));
		graphics.centeredText(font, String.valueOf(line.count), countX + 25, y + 6, WHITE);
		smallButton(graphics, countX + 38, y + 4, "+", mouseX, mouseY, click -> change(line, step()));

		String numbers = Text.number(progress.have()) + " / " + Text.number(progress.need());
		rightText(graphics, numbers, right - 18, y + 4, progress.have() >= progress.need() ? GREEN : GREY);
		bar(graphics, right - 18 - 62, y + 15, 62, (double) progress.have() / progress.need());
		smallButton(graphics, right - 12, y + 4, "x", mouseX, mouseY, click -> change(line, -line.count));
	}

	private boolean isOneOf(ItemStack stack, Thing wanted) {
		return switch (wanted) {
			case Thing.Plain(String key) -> Highlights.any(Stream.of(key), tracker).test(stack);
			case Gear gear -> Things.of(stack) instanceof Gear found && found.covers(gear);
		};
	}

	private String title(ItemStack stack) {
		Thing thing = Things.wanted(stack);
		if (thing instanceof Thing.Plain(String key)) return Things.name(key, tracker.registries());
		return stack.getHoverName().getString();
	}

	private void change(Kit.Line line, int by) {
		tracker.kit().add(line.stack, by);
		tracker.changed();
	}

	private List<Component> details(Kit.Line line, KitPlan.Line progress) {
		List<Component> text = new ArrayList<>(getTooltipFromItem(minecraft, line.stack));
		if (line.thing() instanceof Gear gear && !gear.isBook()) text.add(Text.colored("Click to change enchantments", ChatFormatting.YELLOW));
		text.add(Component.empty());
		int missing = progress.need() - progress.have();
		text.add(Component.literal(missing == 0 ? "You have enough" : Text.number(missing) + " still missing"));
		List<String> where = tracker.whereIs(line.thing());
		where.stream().limit(WHERE_LINES).forEach(found -> text.add(Text.grey(found)));
		if (where.size() > WHERE_LINES) text.add(Text.grey("and " + (where.size() - WHERE_LINES) + " more places"));
		if (!where.isEmpty()) text.add(Text.colored("Right-click to light up the chests", ChatFormatting.YELLOW));
		return text;
	}
}
