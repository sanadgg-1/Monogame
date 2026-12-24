package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import sanadianhud.SanadianHud;
import sanadianhud.Smooth;

@Mixin(Checkbox.class)
abstract class CheckboxMixin extends AbstractWidget {
	@Shadow
	private boolean selected;
	@Unique
	private final Smooth sanadianhud$hot = new Smooth(18);

	private CheckboxMixin(int x, int y, int width, int height, Component message) {
		super(x, y, width, height, message);
	}

	@WrapOperation(method = "extractContents", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIII)V"))
	private void sanadianhud$draw(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int drawnWidth, int drawnHeight, int color, Operation<Void> original) {
		if (SanadianHud.menus() == null || !SanadianHud.menus().modernButtons()) original.call(graphics, pipeline, sprite, x, y, drawnWidth, drawnHeight, color);
		else SanadianHud.menus().checkbox(graphics, x, y, drawnWidth, selected, sanadianhud$hot.to(isHoveredOrFocused() ? 1 : 0), alpha);
	}
}
