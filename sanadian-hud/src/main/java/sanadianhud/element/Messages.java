package sanadianhud.element;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Hud;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import sanadianhud.Canvas;
import sanadianhud.Style;

/** The name of the item you switch to, and the short messages above the hotbar. */
public final class Messages extends Element {
	private static final float HEIGHT = 13;

	public Messages() {
		super("messages", "Item names and messages", "The name of the item you pick, and short messages above the hotbar, on a small panel", Home.BOTTOM, 1, true);
	}

	@Override
	public boolean movable() {
		return false;
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		return false;
	}

	@Override
	protected void draw(Canvas canvas) {}

	public void drawItemName(Canvas canvas) {
		Hud hud = client.gui.hud;
		if (hud.toolHighlightTimer <= 0 || hud.lastToolHighlight.isEmpty()) return;
		MutableComponent name = Component.empty().append(hud.lastToolHighlight.getHoverName()).withStyle(hud.lastToolHighlight.getRarity().color());
		if (hud.lastToolHighlight.has(DataComponents.CUSTOM_NAME)) name.withStyle(ChatFormatting.ITALIC);
		float middle = canvas.graphics.guiHeight() - 59 + (client.gameMode.canHurtPlayer() ? 0 : 14) + 2;
		pill(canvas, name, middle, hud.toolHighlightTimer / 10F, Style.TEXT);
	}

	public void drawMessage(Canvas canvas) {
		Hud hud = client.gui.hud;
		if (hud.overlayMessageString == null || hud.overlayMessageTime <= 0) return;
		float left = hud.overlayMessageTime - client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		int color = hud.animateOverlayMessageColor ? Mth.hsvToArgb(left / 50, 0.5F, 1, 255) : Style.TEXT;
		pill(canvas, hud.overlayMessageString, canvas.graphics.guiHeight() - 73, left / 20, color);
	}

	private static void pill(Canvas canvas, Component text, float middle, float alpha, int color) {
		canvas.alpha = Math.clamp(alpha, 0F, 1F);
		float width = canvas.width(Canvas.Type.MEDIUM, text) + 12;
		float x = (canvas.graphics.guiWidth() - width) / 2;
		canvas.panel(x, middle - HEIGHT / 2, width, HEIGHT);
		canvas.text(Canvas.Type.MEDIUM, text, x + 6, middle, color);
		canvas.alpha = 1;
	}
}
