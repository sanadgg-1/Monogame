package sanadianhud.test.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import sanadianhud.Canvas;
import sanadianhud.SanadianHud;
import sanadianhud.element.Element;
import sanadianhud.test.Meter;

@Mixin(value = SanadianHud.class, remap = false)
abstract class MeterMixin {
	@WrapMethod(method = "layout")
	private void layout(GuiGraphicsExtractor graphics, Operation<Void> original) {
		Meter.begin();
		original.call(graphics);
		Meter.end("layout");
	}

	@WrapMethod(method = "draw")
	private static boolean draw(Element element, GuiGraphicsExtractor graphics, Consumer<Canvas> draw, Operation<Boolean> original) {
		Meter.begin();
		boolean drawn = original.call(element, graphics, draw);
		Meter.end(element.id);
		return drawn;
	}
}
