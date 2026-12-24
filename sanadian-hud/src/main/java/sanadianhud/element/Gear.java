package sanadianhud.element;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;

/** Armor and tools with how much durability they have left. */
public final class Gear extends Element {
	private static final float ROW = 17;
	private static final float LOW = 0.1F;
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};

	private final Option.Choice show = choice("show", "Durability", "How the durability is written", "Uses left", "Uses left", "Percent");
	private final Option.Toggle hands = toggle("hands", "Items in your hands", "Also the tool or shield you hold", true);
	private final List<ItemStack> worn = new ArrayList<>();
	private float textWidth;

	public Gear() {
		super("gear", "Gear", "The durability of your armor and tools. It blinks when something is about to break", Home.BOTTOM_RIGHT, 0.75F, true);
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		worn.clear();
		for (EquipmentSlot slot : SLOTS) {
			ItemStack stack = client.player.getItemBySlot(slot);
			if (stack.isDamageableItem() && (hands.on() || slot.isArmor())) worn.add(stack);
		}
		if (worn.isEmpty() && preview) worn.addAll(List.of(new ItemStack(Items.NETHERITE_HELMET), new ItemStack(Items.NETHERITE_CHESTPLATE), new ItemStack(Items.NETHERITE_LEGGINGS), new ItemStack(Items.NETHERITE_BOOTS)));
		textWidth = 0;
		for (ItemStack stack : worn) textWidth = Math.max(textWidth, canvas.width(Canvas.Type.MEDIUM, text(stack)));
		width = 3 + 16 + 4 + textWidth + 5;
		height = worn.size() * ROW + 3;
		return !worn.isEmpty();
	}

	private String text(ItemStack stack) {
		int left = stack.getMaxDamage() - stack.getDamageValue();
		return show.is("Percent") ? Mth.ceil(100F * left / stack.getMaxDamage()) + "%" : String.valueOf(left);
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.panel(0, 0, width, height);
		float y = 2;
		for (ItemStack stack : worn) {
			float left = 1 - (float) stack.getDamageValue() / stack.getMaxDamage();
			float blink = left < LOW ? 0.6F + 0.4F * Mth.sin(Util.getMillis() % 700 / 700F * Mth.TWO_PI) : 1;
			canvas.item(stack, 3, y);
			canvas.itemBars(stack, 3, y);
			canvas.text(Canvas.Type.MEDIUM, text(stack), 23, y + 8, Colors.fade(Colors.health(left), blink));
			y += ROW;
		}
	}
}
