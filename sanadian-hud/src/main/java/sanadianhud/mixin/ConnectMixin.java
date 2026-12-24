package sanadianhud.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.SanadianHud;

@Mixin(ConnectScreen.class)
abstract class ConnectMixin {
	@Inject(method = "startConnecting", at = @At("HEAD"))
	private static void sanadianhud$remember(Screen parent, Minecraft client, ServerAddress address, ServerData server, boolean quick, TransferState transfer, CallbackInfo info) {
		SanadianHud.features().reconnect.onConnect(address, server);
	}
}
