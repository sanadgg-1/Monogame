package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.world.entity.Entity;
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

	@WrapOperation(method = "handleEntityEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/ParticleEngine;createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;I)V"))
	private void sanadianhud$sparks(ParticleEngine particles, Entity entity, ParticleOptions kind, int ticks, Operation<Void> original) {
		int shown = entity == Minecraft.getInstance().player ? SanadianHud.features().totemPop.sparks(ticks) : ticks;
		// Even one that lasts no time at all would spray once.
		if (shown > 0) original.call(particles, entity, kind, shown);
	}
}
