package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import sanadianhud.SanadianHud;
import sanadianhud.Smooth;

@Mixin(AbstractSliderButton.class)
abstract class SliderMixin extends AbstractWidget {
	@Shadow
	protected double value;
	@Unique
	private final Smooth sanadianhud$hot = new Smooth(18);

	private SliderMixin(int x, int y, int width, int height, Component message) {
		super(x, y, width, height, message);
	}

	/** The game draws the background first and the handle second. */
	@WrapOperation(method = "extractWidgetRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIII)V"))
	private void sanadianhud$draw(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int drawnWidth, int drawnHeight, int color, Operation<Void> original) {
		if (SanadianHud.menus() == null || !SanadianHud.menus().modernButtons()) original.call(graphics, pipeline, sprite, x, y, drawnWidth, drawnHeight, color);
		else if (sprite.getPath().contains("handle")) SanadianHud.menus().slider(graphics, this, value, sanadianhud$hot.to(active && isHoveredOrFocused() ? 1 : 0), alpha);
	}
}
