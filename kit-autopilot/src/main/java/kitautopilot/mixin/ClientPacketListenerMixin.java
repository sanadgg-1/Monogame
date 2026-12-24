package kitautopilot.mixin;

import kitautopilot.Clicks;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	@Inject(method = "handleContainerContent", at = @At("TAIL"))
	private void afterContainerContent(ClientboundContainerSetContentPacket packet, CallbackInfo info) {
		Clicks.onFullUpdate(packet.containerId());
	}
}
