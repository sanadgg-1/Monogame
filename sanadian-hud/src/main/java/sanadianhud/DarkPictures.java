package sanadianhud;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

/** Turns the light grey of inventories into dark grey while the game loads its pictures. Everything with a colour stays. */
public final class DarkPictures {
	/** Brightness of the original grey, and the colour it becomes. */
	private static final int[][] SHADES = {{0, 0xFF0A0B0C}, {55, 0xFF0E0E10}, {85, 0xFF101012}, {139, Style.DEEP}, {198, Style.WINDOW}, {255, 0xFF2E3234}};
	private static final int LARGEST_DIFFERENCE = 14;
	/** The same for the parchment behind enchantments, recipes and text. */
	private static final int[][] PARCHMENT_SHADES = {{0, 0xFF0A0B0C}, {51, 0xFF0E0E10}, {81, Style.DEEP}, {109, 0xFF1F1F23}, {160, 0xFF2A292F}, {224, 0xFF3C3C42}, {255, 0xFF404046}};
	/** A picture without at least this part of light grey comes from a dark texture pack. */
	private static final float LIGHT_PART = 0.06F;
	private static final int LIGHT = 150;
	/** Light symbols that stand out better the way they are. */
	private static final List<String> KEEP = List.of("map", "bundle", "progress", "arrow", "bubbles", "level", "error");
	private static final String SELECTED_SLOT = "slot_highlight";
	private static final float SELECTED_STRENGTH = 0.3F;
	private static final String EMPTY_SLOT = "container/slot/";
	private static final int EMPTY_SLOT_COLOR = 0x4C4C52;

	private DarkPictures() {}

	/** For pictures that are files of their own. */
	public static void texture(Identifier file, NativeImage image) {
		String path = file.getPath();
		if (on() && (path.startsWith("textures/gui/container/") || path.equals("textures/gui/recipe_book.png")) && light(image)) darken(image);
	}

	/** For small pictures that the game puts together on one sheet. */
	public static void sprite(Identifier name, NativeImage image) {
		String path = name.getPath();
		if (!on() || !path.startsWith("container/") && !path.startsWith("recipe_book/") || KEEP.stream().anyMatch(path::contains)) return;
		if (path.startsWith(EMPTY_SLOT)) recolor(image, (color, grey) -> color & 0xFF000000 | EMPTY_SLOT_COLOR);
		else if (path.contains(SELECTED_SLOT)) recolor(image, (color, grey) -> Colors.fade(color, SELECTED_STRENGTH));
		else darken(image);
	}

	private static boolean on() {
		return SanadianHud.menus() != null && SanadianHud.menus().dark.on();
	}

	private static void darken(NativeImage image) {
		recolor(image, (color, grey) -> color & 0xFF000000 | shade(SHADES, grey) & 0xFFFFFF);
		if (image.format() != NativeImage.Format.RGBA) return;
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int color = image.getPixel(x, y);
				if (parchment(color)) image.setPixel(x, y, color & 0xFF000000 | shade(PARCHMENT_SHADES, ARGB.red(color)) & 0xFFFFFF);
			}
		}
	}

	private static boolean parchment(int color) {
		float red = ARGB.red(color);
		return ARGB.alpha(color) != 0 && red > 40 && Math.abs(ARGB.green(color) / red - 0.905F) < 0.012F && Math.abs(ARGB.blue(color) / red - 0.71F) < 0.015F;
	}

	private interface Recolor {
		int color(int color, int grey);
	}

	private static void recolor(NativeImage image, Recolor change) {
		if (image.format() != NativeImage.Format.RGBA) return;
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int color = image.getPixel(x, y);
				int grey = grey(color);
				if (grey >= 0) image.setPixel(x, y, change.color(color, grey));
			}
		}
	}

	private static boolean light(NativeImage image) {
		if (image.format() != NativeImage.Format.RGBA) return false;
		int light = 0;
		int all = 0;
		for (int y = 0; y < image.getHeight(); y += 2) {
			for (int x = 0; x < image.getWidth(); x += 2) {
				int color = image.getPixel(x, y);
				if (ARGB.alpha(color) == 0) continue;
				all++;
				if (grey(color) > LIGHT) light++;
			}
		}
		return light > all * LIGHT_PART;
	}

	/** The brightness of a grey pixel, or -1 when it is see-through or has a colour. */
	private static int grey(int color) {
		if (ARGB.alpha(color) == 0) return -1;
		int most = Math.max(ARGB.red(color), Math.max(ARGB.green(color), ARGB.blue(color)));
		int least = Math.min(ARGB.red(color), Math.min(ARGB.green(color), ARGB.blue(color)));
		return most - least > LARGEST_DIFFERENCE ? -1 : (most + least) / 2;
	}

	private static int shade(int[][] shades, int brightness) {
		int i = 1;
		while (shades[i][0] < brightness) i++;
		return Colors.mix(shades[i - 1][1], shades[i][1], (float) (brightness - shades[i - 1][0]) / (shades[i][0] - shades[i - 1][0]));
	}
}
