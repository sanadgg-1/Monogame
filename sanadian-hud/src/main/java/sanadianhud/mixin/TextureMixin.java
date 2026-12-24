package sanadianhud.mixin;

import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sanadianhud.DarkPictures;

@Mixin(TextureContents.class)
abstract class TextureMixin {
	@Inject(method = "load", at = @At("RETURN"))
	private static void sanadianhud$darken(ResourceManager resources, Identifier file, CallbackInfoReturnable<TextureContents> info) {
		DarkPictures.texture(file, info.getReturnValue().image());
	}
}
