package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.Optional;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sanadianhud.SanadianHud;

@Mixin(ItemStack.class)
abstract class ItemMixin {
	@ModifyReturnValue(method = "getTooltipImage", at = @At("RETURN"))
	private Optional<TooltipComponent> sanadianhud$inside(Optional<TooltipComponent> image) {
		return image.isPresent() ? image : SanadianHud.features().preview.picture((ItemStack) (Object) this);
	}
}
