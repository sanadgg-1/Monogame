package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import sanadianhud.SanadianHud;
import sanadianhud.Smooth;

@Mixin(AbstractButton.class)
abstract class ButtonMixin extends AbstractWidget {
	@Shadow
	private Supplier<Boolean> overrideRenderHighlightedSprite;
	@Unique
	private final Smooth sanadianhud$hot = new Smooth(18);

	private ButtonMixin(int x, int y, int width, int height, Component message) {
		super(x, y, width, height, message);
	}

	@WrapMethod(method = "extractDefaultSprite")
	private void sanadianhud$draw(GuiGraphicsExtractor graphics, Operation<Void> original) {
		if (SanadianHud.menus() == null || !SanadianHud.menus().modernButtons()) {
			original.call(graphics);
			return;
		}
		boolean hot = active && (overrideRenderHighlightedSprite != null ? overrideRenderHighlightedSprite.get() : isHoveredOrFocused());
		SanadianHud.menus().button(graphics, this, sanadianhud$hot.to(hot ? 1 : 0), alpha);
	}
}
