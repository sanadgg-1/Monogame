package sanadianhud;

import net.minecraft.client.multiplayer.chat.GuiMessage;

/** Finds the message under the mouse. The game's chat implements this through a mixin. */
public interface ChatLines {
	/** The message at a place on the screen, or null. */
	GuiMessage sanadianhud$at(double x, double y, int screenHeight);
}
