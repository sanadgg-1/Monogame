package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import sanadianhud.Letters;

/** Larger and smaller text gets letters of its own size. */
@Mixin(GuiTextRenderState.class)
abstract class TextStateMixin {
	@Shadow
	@Final
	public Matrix3x2fc pose;

	@WrapMethod(method = "ensurePrepared")
	private Font.PreparedText sanadianhud$sharpLetters(Operation<Font.PreparedText> original) {
		Letters.startText(pose);
		try {
			return original.call();
		} finally {
			Letters.endText();
		}
	}
}
