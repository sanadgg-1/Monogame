package sanadianhud.element;

import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Smooth;
import sanadianhud.Style;

public final class Hotbar extends Element {
	private static final int SLOT = 20;
	private static final int WIDTH = 182;
	private static final int HEIGHT = 22;

	private final Option.Toggle numbers = toggle("numbers", "Slot numbers", "Small numbers in the corners of the slots", false);
	private final Option.Toggle lift = toggle("lift", "Lift the held item", "The item in your hand stands out a little", true);
	private final Smooth slot = new Smooth(26);
	private final Smooth[] lifted = new Smooth[9];

	public Hotbar() {
		super("hotbar", "Hotbar", "A see-through bar with a marker that glides to the slot you pick", Home.BOTTOM, 1, true);
		for (int i = 0; i < lifted.length; i++) lifted[i] = new Smooth(18);
	}

	@Override
	protected float ownDistance() {
		return 2;
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		width = WIDTH;
		height = HEIGHT;
		return true;
	}

	@Override
	protected void draw(Canvas canvas) {
		Player player = client.player;
		int selected = player.getInventory().getSelectedSlot();
		canvas.panel(0, 0, WIDTH, HEIGHT);
		float x = 1 + slot.to(selected) * SLOT;
		float radius = Math.min(6, canvas.style.corners.value());
		canvas.glow(x, 1, SLOT, SLOT, radius, 4, Colors.fade(canvas.style.accent(0.5F), 0.45F));
		canvas.round(x, 1, SLOT, SLOT, radius, Colors.fade(canvas.style.accent(0.4F), 0.3F));
		canvas.outline(x, 1, SLOT, SLOT, radius, 2, canvas.style.accent(0.4F));

		for (int i = 0; i < 9; i++) {
			float up = lifted[i].to(i == selected && lift.on() ? 1 : 0);
			if (numbers.on()) canvas.text(Canvas.Type.SMALL, String.valueOf(i + 1), 3.5F + i * SLOT, 4.5F, i == selected ? Style.TEXT : Colors.fade(Style.FAINT, 0.6F));
			item(canvas, player, player.getInventory().getItem(i), 3 + i * SLOT, 3, up);
		}

		ItemStack offhand = player.getOffhandItem();
		boolean left = player.getMainArm() == HumanoidArm.RIGHT;
		if (!offhand.isEmpty()) {
			float offhandX = left ? -HEIGHT - 4 : WIDTH + 4;
			canvas.panel(offhandX, 0, HEIGHT, HEIGHT);
			item(canvas, player, offhand, offhandX + 3, 3, 0);
		}
		if (client.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR) {
			float ready = client.player.getAttackStrengthScale(client.getDeltaTracker().getGameTimeDeltaPartialTick(false));
			if (ready < 1) {
				canvas.bar(x + 2, 24, SLOT - 4, 2, 0, 1, 0x90000000, 0x90000000);
				canvas.bar(x + 2, 24, SLOT - 4, 2, 0, ready, canvas.style.accent(0), canvas.style.accent(1));
			}
		}
	}

	private void item(Canvas canvas, Player player, ItemStack stack, float x, float y, float up) {
		if (stack.isEmpty()) return;
		float pop = Math.max(0, stack.getPopTime() - client.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		float squeeze = 1 + pop / 5;
		float larger = 1 + 0.12F * up;
		canvas.push(x + 8, y + 12, 1);
		canvas.graphics.pose().scale(larger / squeeze, larger * (squeeze + 1) / 2);
		canvas.graphics.pose().translate(-8, -12);
		canvas.graphics.item(player, stack, 0, 0, 1);
		canvas.pop();
		canvas.push(x, y, 1);
		canvas.graphics.itemDecorations(client.font, stack, 0, 0);
		canvas.pop();
	}
}
