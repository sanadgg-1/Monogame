package sanadianhud.mixin;

import java.util.function.Consumer;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.SanadianHud;

@Mixin(ItemContainerContents.class)
abstract class ContentsMixin {
	/** The picture shows more than the list of five items. */
	@Inject(method = "addToTooltip", at = @At("HEAD"), cancellable = true)
	private void sanadianhud$noList(Item.TooltipContext context, Consumer<Component> lines, TooltipFlag flag, DataComponentGetter components, CallbackInfo info) {
		if (SanadianHud.features().preview.replacesList()) info.cancel();
	}
}
