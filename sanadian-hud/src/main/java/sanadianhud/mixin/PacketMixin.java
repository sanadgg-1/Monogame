package sanadianhud.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.world.entity.EntityEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.SanadianHud;
import sanadianhud.ServerWatch;

@Mixin(ClientPacketListener.class)
abstract class PacketMixin {
	@Inject(method = "handleSetTime", at = @At("TAIL"))
	private void sanadianhud$measure(ClientboundSetTimePacket packet, CallbackInfo info) {
		ServerWatch.onTime(packet.gameTime());
	}

	@Inject(method = "handleEntityEvent", at = @At("TAIL"))
	private void sanadianhud$totem(ClientboundEntityEventPacket packet, CallbackInfo info) {
		Minecraft client = Minecraft.getInstance();
		if (packet.getEventId() == EntityEvent.PROTECTED_FROM_DEATH && client.player != null && packet.getEntity(client.level) == client.player) SanadianHud.onTotem();
	}
}
