package sanadianhud;

import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2fc;

/** Swaps the game's own lettering for the modern one in chat, menus and tooltips. Signs, books and names in the world stay the way they are. */
public final class Letters {
	/** The font is made for each number of screen pixels per unit, so it is always sharp. */
	static final int LARGEST = 8;
	private static final FontDescription[] SIZES = IntStream.rangeClosed(1, LARGEST).mapToObj(size -> new FontDescription.Resource(Identifier.fromNamespaceAndPath("sanadianhud", "medium_" + size))).toArray(FontDescription[]::new);
	private static final float SHADOW = 0.6F;

	private static int worldDepth;
	/** Screen pixels per unit of the text that is being prepared, or 0 when it is only measured. */
	private static int pixels;

	private Letters() {}

	private static boolean on() {
		return worldDepth == 0 && SanadianHud.menus() != null && SanadianHud.style().everywhere();
	}

	private static int size() {
		return Math.clamp(pixels > 0 ? pixels : Minecraft.getInstance().getWindow().getGuiScale(), 1, LARGEST);
	}

	public static FontDescription choose(FontDescription font) {
		return font.equals(FontDescription.DEFAULT) && on() ? SIZES[size() - 1] : font;
	}

	/** The shadow of smooth letters is closer, on a whole pixel. */
	public static float shadow(float original) {
		return on() ? Math.max(1, Math.round(SHADOW * size())) / (float) size() : original;
	}

	public static void startText(Matrix3x2fc pose) {
		pixels = Math.max(1, Math.round((float) Math.hypot(pose.m00(), pose.m01()) * Minecraft.getInstance().getWindow().getGuiScale()));
	}

	public static void endText() {
		pixels = 0;
	}

	public static void startWorld() {
		worldDepth++;
	}

	public static void endWorld() {
		worldDepth--;
	}
}
