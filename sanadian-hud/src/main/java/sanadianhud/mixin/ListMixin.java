package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sanadianhud.Canvas;
import sanadianhud.Rolling;

@Mixin(AbstractSelectionList.class)
abstract class ListMixin {
	/** While it rolls, the rows stop on every pixel of the screen and not only on every pixel of the menu. */
	@WrapOperation(method = "extractWidgetRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/AbstractSelectionList;extractListItems(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"))
	private void sanadianhud$items(AbstractSelectionList<?> list, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, Operation<Void> original) {
		float rest = this instanceof Rolling rolling ? rolling.sanadianhud$rest() : 0;
		if (rest == 0) {
			original.call(list, graphics, mouseX, mouseY, partialTick);
			return;
		}
		Canvas canvas = new Canvas(graphics);
		canvas.pushWhole(0, -rest, 1);
		original.call(list, graphics, mouseX, mouseY, partialTick);
		canvas.pop();
	}
}
