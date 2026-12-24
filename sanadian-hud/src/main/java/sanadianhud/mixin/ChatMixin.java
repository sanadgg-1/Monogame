package sanadianhud.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sanadianhud.Chat;
import sanadianhud.ChatLines;
import sanadianhud.SanadianHud;

@Mixin(ChatComponent.class)
abstract class ChatMixin implements ChatLines {
	@Shadow
	@Final
	private List<GuiMessage> allMessages;
	@Shadow
	@Final
	private List<GuiMessage.Line> trimmedMessages;
	@Unique
	private static final int CHAT_BOTTOM = 40;
	@Unique
	private Component sanadianhud$original;

	@Shadow
	private int chatScrollbarPos;

	@Shadow
	protected abstract int getLineHeight();

	@Shadow
	protected abstract double getScale();

	@Shadow
	protected abstract int getWidth();

	@Shadow
	public abstract int getLinesPerPage();

	/** The same places that the game draws the lines at. */
	@Override
	public GuiMessage sanadianhud$at(double x, double y, int screenHeight) {
		double scale = getScale();
		int line = (int) Math.floor((Math.floor((screenHeight - CHAT_BOTTOM) / scale) - y / scale) / getLineHeight());
		int index = line + chatScrollbarPos;
		boolean inside = line >= 0 && line < getLinesPerPage() && index < trimmedMessages.size() && x >= 0 && x <= getWidth() + 12 * scale;
		return inside ? trimmedMessages.get(index).parent() : null;
	}

	@WrapMethod(method = "addMessage")
	private void sanadianhud$receive(Component contents, MessageSignature signature, GuiMessageSource source, GuiMessageTag tag, Operation<Void> original) {
		Chat.Shown shown = SanadianHud.chat().receive(contents, tag, allMessages, trimmedMessages);
		sanadianhud$original = contents;
		original.call(shown.content(), signature, source, shown.tag());
	}

	/** The log keeps the message as it came. */
	@ModifyArg(method = "addMessage", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;logChatMessage(Lnet/minecraft/client/multiplayer/chat/GuiMessage;)V"))
	private GuiMessage sanadianhud$log(GuiMessage shown) {
		return new GuiMessage(shown.addedTime(), sanadianhud$original, shown.signature(), shown.source(), shown.tag());
	}

	@ModifyConstant(method = {"addMessageToDisplayQueue", "addMessageToQueue"}, constant = @Constant(intValue = 100))
	private int sanadianhud$remember(int messages) {
		return SanadianHud.chat().memory();
	}

	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix3x2fStack;pushMatrix()Lorg/joml/Matrix3x2fStack;", shift = At.Shift.AFTER))
	private void sanadianhud$slide(GuiGraphicsExtractor graphics, Font font, int ticks, int mouseX, int mouseY, ChatComponent.DisplayMode mode, boolean insertions, CallbackInfo info) {
		graphics.pose().translate(0, SanadianHud.chat().slide() * getLineHeight());
	}
}
