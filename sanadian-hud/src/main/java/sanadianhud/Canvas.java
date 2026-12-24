package sanadianhud;

import com.mojang.blaze3d.platform.Window;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2fStack;

/** Draws round shapes and text that land exactly on the pixels of the screen, whatever the GUI scale. */
public final class Canvas {
	private static final int BORDER = 0x24FFFFFF;
	private static final int SHADOW = 0x8C000000;
	private static final float SHADOW_OFFSET = 0.6F;
	private static final int BAR_STRIPS = 14;
	private static final int REMEMBERED = 2000;
	private static final int REMEMBERED_FRAMES = 600;

	/** Putting letters in order and measuring them takes far longer than looking them up, and most text is the same in every frame. */
	private static final Map<Written, Line> LINES = new HashMap<>();
	private static long forgetAt;

	/** @param text a string or a component */
	private record Written(Type type, int size, Object text) {}

	/** @param black the same letters for the shadow, without the colours that are part of the text */
	private record Line(FormattedCharSequence letters, FormattedCharSequence black, int width) {}

	/** The lettering sizes, with the height of a capital letter. */
	public enum Type {
		MEDIUM(6.1F, 1), BOLD(6.1F, 1), SMALL(4.7F, 0.7F), TITLE(8.75F, 1.5F);

		private final float capital;
		private final float minecraftScale;
		private final FontDescription[] sizes = IntStream.rangeClosed(1, Letters.LARGEST)
				.mapToObj(size -> new FontDescription.Resource(Identifier.fromNamespaceAndPath("sanadianhud", name().toLowerCase(Locale.ROOT) + "_" + size))).toArray(FontDescription[]::new);

		Type(float capital, float minecraftScale) {
			this.capital = capital;
			this.minecraftScale = minecraftScale;
		}
	}

	public final GuiGraphicsExtractor graphics;
	public final Style style = SanadianHud.style();
	private final Font font = Minecraft.getInstance().font;
	private final int guiScale;
	/** Fades everything that is drawn. */
	public float alpha = 1;
	/** Fades the whole panel on top of that. */
	private float seen = 1;
	private boolean shadows;

	public Canvas(GuiGraphicsExtractor graphics) {
		this.graphics = graphics;
		Window window = Minecraft.getInstance().getWindow();
		guiScale = Math.max(1, window.getGuiScale());
	}

	/** For what is drawn right on the world, where lettering needs a shadow. */
	public static Canvas onWorld(GuiGraphicsExtractor graphics) {
		Canvas canvas = new Canvas(graphics);
		canvas.shadows = canvas.style.shadow.on();
		return canvas;
	}

	// Position

	public void push(float x, float y, float scale) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale, scale);
	}

	public void pop() {
		graphics.pose().popMatrix();
	}

	/** The same, but starting on a whole pixel. All parts of something that slides then move together instead of one after the other. */
	public void pushWhole(float x, float y, float scale) {
		push(x, y, scale);
		Matrix3x2fStack pose = graphics.pose();
		pose.m20 = whole(pose.m20());
		pose.m21 = whole(pose.m21());
	}

	/** The nearest place on the screen that is a whole pixel. */
	public float whole(float place) {
		return Math.round(place * guiScale) / (float) guiScale;
	}

	/** Fades everything that is drawn from now on, whatever else fades. */
	public Canvas seen(float seen) {
		this.seen = Math.clamp(seen, 0F, 1F);
		return this;
	}

	/** Screen pixels per unit at the current scale. */
	public float pixels() {
		return graphics.pose().m00() * guiScale;
	}

	/** The nearest scale that keeps pixels whole, or some steps below it. It never goes below half the usual size. */
	public static float wholeScale(float scale, int stepsSmaller) {
		int guiScale = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
		int pixels = Math.max(1, Math.round(scale * guiScale));
		int least = Math.min(pixels, Math.ceilDiv(guiScale, 2));
		return Math.max(least, pixels - stepsSmaller) / (float) guiScale;
	}

	/** A rectangle in screen pixels. */
	private record Pixels(int x, int y, int width, int height) {}

	private Pixels pixels(float x, float y, float width, float height) {
		Matrix3x2fStack pose = graphics.pose();
		int left = Math.round((pose.m20() + x * pose.m00()) * guiScale);
		int top = Math.round((pose.m21() + y * pose.m11()) * guiScale);
		int right = Math.round((pose.m20() + (x + width) * pose.m00()) * guiScale);
		int bottom = Math.round((pose.m21() + (y + height) * pose.m11()) * guiScale);
		return new Pixels(left, top, Math.max(1, right - left), Math.max(1, bottom - top));
	}

	private void inPixels(Runnable draw) {
		graphics.pose().pushMatrix();
		graphics.pose().identity();
		graphics.pose().scale(1F / guiScale, 1F / guiScale);
		draw.run();
		graphics.pose().popMatrix();
	}

	private int faded(int color) {
		float left = alpha * seen;
		return left >= 1 ? color : Colors.fade(color, left);
	}

	// Shapes

	/** The standard background: the blurred world with a dark tint. */
	public void panel(float x, float y, float width, float height) {
		if (style.blur.on() && Frost.ready()) frost(x, y, width, height, style.corners.value());
		round(x, y, width, height, style.corners.value(), Colors.fade(Style.DEEP, style.opacity.value() / 100F));
		if (style.border.on() && style.opacity.value() > 0) outline(x, y, width, height, style.corners.value(), 1, BORDER);
	}

	private void frost(float x, float y, float width, float height, float radius) {
		Pixels at = pixels(x, y, width, height);
		int r = Math.min(Math.round(radius * pixels()), Math.min(at.width, at.height) / 2);
		int right = at.width - r;
		int low = at.height - r;
		AbstractTexture disc = Minecraft.getInstance().getTextureManager().getTexture(Shapes.disc(Math.max(r, 2)));
		inPixels(() -> {
			if (r > 0) {
				Frost.draw(graphics, disc, at.x, at.y, r, r, 0, 0, 0.5F, 0.5F, alpha * seen);
				Frost.draw(graphics, disc, at.x + right, at.y, r, r, 0.5F, 0, 1, 0.5F, alpha * seen);
				Frost.draw(graphics, disc, at.x, at.y + low, r, r, 0, 0.5F, 0.5F, 1, alpha * seen);
				Frost.draw(graphics, disc, at.x + right, at.y + low, r, r, 0.5F, 0.5F, 1, 1, alpha * seen);
				Frost.draw(graphics, disc, at.x + r, at.y, right - r, r, 0.5F, 0.5F, 0.5F, 0.5F, alpha * seen);
				Frost.draw(graphics, disc, at.x + r, at.y + low, right - r, r, 0.5F, 0.5F, 0.5F, 0.5F, alpha * seen);
			}
			Frost.draw(graphics, disc, at.x, at.y + r, at.width, low - r, 0.5F, 0.5F, 0.5F, 0.5F, alpha * seen);
		});
	}

	public void round(float x, float y, float width, float height, float radius, int color) {
		round(x, y, width, height, radius, color, color);
	}

	public void round(float x, float y, float width, float height, float radius, int topColor, int bottomColor) {
		Pixels at = pixels(x, y, width, height);
		int top = faded(topColor);
		int bottom = faded(bottomColor);
		int r = Math.min(Math.round(radius * pixels()), Math.min(at.width, at.height) / 2);
		inPixels(() -> {
			if (r <= 0) {
				graphics.fillGradient(at.x, at.y, at.x + at.width, at.y + at.height, top, bottom);
				return;
			}
			Identifier disc = Shapes.disc(r);
			corners(disc, at, r, 2 * r, top, bottom);
			graphics.fill(at.x + r, at.y, at.x + at.width - r, at.y + r, top);
			graphics.fillGradient(at.x, at.y + r, at.x + at.width, at.y + at.height - r, top, bottom);
			graphics.fill(at.x + r, at.y + at.height - r, at.x + at.width - r, at.y + at.height, bottom);
		});
	}

	/** A line of whole screen pixels along the inside of the edge. */
	public void outline(float x, float y, float width, float height, float radius, int thickness, int color) {
		Pixels at = pixels(x, y, width, height);
		int tint = faded(color);
		int r = Math.min(Math.round(radius * pixels()), Math.min(at.width, at.height) / 2);
		int right = at.x + at.width;
		int bottom = at.y + at.height;
		inPixels(() -> {
			int corner = r > thickness ? r : 0;
			if (corner > 0) corners(Shapes.ring(r, thickness), at, r, 2 * r, tint, tint);
			graphics.fill(at.x + corner, at.y, right - corner, at.y + thickness, tint);
			graphics.fill(at.x + corner, bottom - thickness, right - corner, bottom, tint);
			int inset = corner > 0 ? corner : thickness;
			graphics.fill(at.x, at.y + inset, at.x + thickness, bottom - inset, tint);
			graphics.fill(right - thickness, at.y + inset, right, bottom - inset, tint);
		});
	}

	/** Soft light around a round rectangle. */
	public void glow(float x, float y, float width, float height, float radius, float distance, int color) {
		if (!style.glow.on()) return;
		Pixels at = pixels(x, y, width, height);
		int tint = faded(color);
		int r = Math.min(Math.round(radius * pixels()), Math.min(at.width, at.height) / 2);
		int d = Math.max(2, Math.round(distance * pixels()));
		int corner = r + d;
		int size = 2 * corner;
		Pixels around = new Pixels(at.x - d, at.y - d, at.width + 2 * d, at.height + 2 * d);
		Identifier light = Shapes.glow(r, d);
		inPixels(() -> {
			corners(light, around, corner, size, tint, tint);
			int innerWidth = at.width - 2 * r;
			int innerHeight = at.height - 2 * r;
			if (innerWidth > 0) {
				blit(light, at.x + r, around.y, corner, 0, innerWidth, d, 1, d, size, tint);
				blit(light, at.x + r, at.y + at.height, corner, size - d, innerWidth, d, 1, d, size, tint);
			}
			if (innerHeight > 0) {
				blit(light, around.x, at.y + r, 0, corner, d, innerHeight, d, 1, size, tint);
				blit(light, at.x + at.width, at.y + r, size - d, corner, d, innerHeight, d, 1, size, tint);
			}
		});
	}

	private void corners(Identifier texture, Pixels at, int corner, int size, int top, int bottom) {
		int right = at.x + at.width - corner;
		int low = at.y + at.height - corner;
		blit(texture, at.x, at.y, 0, 0, corner, corner, corner, corner, size, top);
		blit(texture, right, at.y, size - corner, 0, corner, corner, corner, corner, size, top);
		blit(texture, at.x, low, 0, size - corner, corner, corner, corner, corner, size, bottom);
		blit(texture, right, low, size - corner, size - corner, corner, corner, corner, corner, size, bottom);
	}

	private void blit(Identifier texture, int x, int y, int u, int v, int width, int height, int fromWidth, int fromHeight, int size, int color) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v, width, height, fromWidth, fromHeight, size, size, color);
	}

	/** The part of a pill from one fraction of its width to another, coloured along the whole pill. */
	public void bar(float x, float y, float width, float height, float from, float to, int leftColor, int rightColor) {
		Pixels at = pixels(x, y, width, height);
		int r = Math.max(1, at.height / 2);
		int full = 2 * r;
		int start = Math.round(Math.clamp(from, 0F, 1F) * at.width);
		int end = Math.round(Math.clamp(to, 0F, 1F) * at.width);
		if (end <= start) return;
		int left = faded(leftColor);
		int right = faded(rightColor);
		Identifier disc = Shapes.disc(r);
		inPixels(() -> {
			int capEnd = Math.min(end, r);
			if (start < capEnd) blit(disc, at.x + start, at.y, start, 0, capEnd - start, full, capEnd - start, full, full, Colors.mix(left, right, (start + capEnd) / 2F / at.width));
			int capStart = Math.max(start, at.width - r);
			if (capStart < end) blit(disc, at.x + capStart, at.y, capStart - at.width + full, 0, end - capStart, full, end - capStart, full, full, Colors.mix(left, right, (capStart + end) / 2F / at.width));
			int strip = Math.max(1, Math.ceilDiv(at.width, BAR_STRIPS));
			int middleEnd = Math.min(end, at.width - r);
			for (int at0 = Math.max(start, r); at0 < middleEnd; ) {
				int next = left == right ? middleEnd : Math.min(middleEnd, (at0 / strip + 1) * strip);
				graphics.fill(at.x + at0, at.y, at.x + next, at.y + full, Colors.mix(left, right, (at0 + next) / 2F / at.width));
				at0 = next;
			}
		});
	}

	/** A straight line with round ends. */
	public void line(float fromX, float fromY, float toX, float toY, float thickness, int color) {
		int steps = Math.max(1, Math.round(Math.max(Math.abs(toX - fromX), Math.abs(toY - fromY)) * pixels()));
		// Round ends of a very thin line cannot be seen.
		float radius = thickness * pixels() < 4 ? 0 : thickness / 2;
		for (int i = 0; i <= steps; i++) round(fromX + (toX - fromX) * i / steps - thickness / 2, fromY + (toY - fromY) * i / steps - thickness / 2, thickness, thickness, radius, color);
	}

	public void fill(float x, float y, float width, float height, int color) {
		Pixels at = pixels(x, y, width, height);
		inPixels(() -> graphics.fill(at.x, at.y, at.x + at.width, at.y + at.height, faded(color)));
	}

	// Text

	private Line line(Type type, Object text) {
		// A new resource pack can bring other letters, so nothing is remembered for long.
		if (Smooth.frame() >= forgetAt || LINES.size() > REMEMBERED) {
			LINES.clear();
			forgetAt = Smooth.frame() + REMEMBERED_FRAMES;
		}
		return LINES.computeIfAbsent(new Written(type, style.modernFont() ? size() : 0, text), key -> {
			Component styled = styled(type, text instanceof Component component ? component : Component.literal((String) text));
			FormattedCharSequence letters = styled.getVisualOrderText();
			return new Line(letters, text instanceof String ? letters : black(styled).getVisualOrderText(), font.width(letters));
		});
	}

	public float width(Type type, String text) {
		return line(type, text).width * letterScale(type);
	}

	public float width(Type type, Component text) {
		return line(type, text).width * letterScale(type);
	}

	/** Draws text with the middle of its capital letters at a height. */
	public void text(Type type, String text, float x, float middle, int color) {
		write(type, text, x, middle, color, false);
	}

	public void text(Type type, Component text, float x, float middle, int color) {
		write(type, text, x, middle, color, false);
	}

	public void text(Type type, Component text, float x, float middle, int color, boolean shadow) {
		write(type, text, x, middle, color, shadow);
	}

	private void write(Type type, Object text, float x, float middle, int color, boolean shadow) {
		int tint = faded(color);
		// The game leaves out text that is almost invisible, or draws it solid.
		if (tint >>> 24 < 8) return;
		Line line = line(type, text);
		float scale = letterScale(type);
		Matrix3x2fStack pose = graphics.pose();
		boolean modern = style.modernFont();
		float capital = modern ? type.capital : 7 * scale;
		float left = Math.round((pose.m20() + x * pose.m00()) * guiScale) / (float) guiScale;
		float baseline = Math.round((pose.m21() + (middle + capital / 2) * pose.m11()) * guiScale) / (float) guiScale;
		float size = scale * pose.m00();
		if (modern && (shadow || shadows)) {
			float offset = Math.max(1, Math.round(SHADOW_OFFSET * size * guiScale)) / (float) guiScale;
			letters(line.black, left + offset, baseline + offset, size, Colors.fade(SHADOW, (tint >>> 24) / 255F), false);
		}
		letters(line.letters, left, baseline, size, tint, !modern);
	}

	private void letters(FormattedCharSequence text, float left, float baseline, float size, int color, boolean shadow) {
		Matrix3x2fStack pose = graphics.pose();
		pose.pushMatrix();
		pose.identity();
		pose.translate(left, baseline);
		pose.scale(size, size);
		pose.translate(0, -7);
		graphics.text(font, text, 0, 0, color, shadow);
		pose.popMatrix();
	}

	/** The same letters without the colours that are part of the text. */
	private static Component black(Component text) {
		MutableComponent black = Component.empty();
		text.visit((look, part) -> {
			black.append(Component.literal(part).withStyle(look.withColor(0)));
			return Optional.empty();
		}, net.minecraft.network.chat.Style.EMPTY);
		return black;
	}

	public void centered(Type type, String text, float center, float middle, int color) {
		text(type, text, center - width(type, text) / 2, middle, color);
	}

	public void centered(Type type, Component text, float center, float middle, int color, boolean shadow) {
		text(type, text, center - width(type, text) / 2, middle, color, shadow);
	}

	public void right(Type type, String text, float right, float middle, int color) {
		text(type, text, right - width(type, text), middle, color);
	}

	/** Cuts text off with dots when it does not fit. */
	public String fit(Type type, String text, float width) {
		if (width(type, text) <= width) return text;
		String cut = text;
		while (!cut.isEmpty() && width(type, cut + "…") > width) cut = cut.substring(0, cut.length() - 1);
		return cut.stripTrailing() + "…";
	}

	/** Cuts text into lines between words. */
	public List<String> wrap(Type type, String text, float width) {
		List<String> lines = new ArrayList<>();
		String line = "";
		for (String word : text.split(" ")) {
			String longer = line.isEmpty() ? word : line + " " + word;
			if (!line.isEmpty() && width(type, longer) > width) {
				lines.add(line);
				line = word;
			} else {
				line = longer;
			}
		}
		lines.add(line);
		return lines;
	}

	private Component styled(Type type, Component text) {
		if (!style.modernFont()) return text;
		FontDescription chosen = type.sizes[size() - 1];
		return Component.empty().withStyle(look -> look.withFont(chosen)).append(text);
	}

	/** The size of the modern letters, in screen pixels per unit. */
	private int size() {
		return Math.clamp(Math.round(pixels()), 1, Letters.LARGEST);
	}

	private float letterScale(Type type) {
		if (style.modernFont() || type.minecraftScale == 1) return 1;
		float pixels = pixels();
		return Math.max(1, Math.round(type.minecraftScale * pixels)) / pixels;
	}

	// Pictures

	/** The game can't draw a see-through item, so one that fades grows and shrinks instead. */
	private boolean pushItem(float x, float y) {
		float size = Math.min(1, alpha * seen);
		if (size < 0.05F) return false;
		push(x + 8 * (1 - size), y + 8 * (1 - size), size);
		return true;
	}

	public void item(ItemStack stack, float x, float y) {
		if (!pushItem(x, y)) return;
		graphics.item(stack, 0, 0);
		pop();
	}

	/** The bar for damage and the grey for cooldowns, without the count. */
	public void itemBars(ItemStack stack, float x, float y) {
		if (!pushItem(x, y)) return;
		graphics.itemDecorations(font, stack, 0, 0, "");
		pop();
	}

	/** One of the game's own pictures, as large as fits while its pixels stay whole. */
	public void sprite(Identifier sprite, float centerX, float centerY, int pictureSize, float size, int color) {
		float pixels = pixels();
		int times = Math.max(1, Math.round(size * pixels / pictureSize));
		int drawn = times * pictureSize;
		Pixels at = pixels(centerX - drawn / pixels / 2, centerY - drawn / pixels / 2, drawn / pixels, drawn / pixels);
		inPixels(() -> graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, at.x, at.y, drawn, drawn, faded(color)));
	}

	public void face(PlayerSkin skin, boolean hat, float centerX, float centerY, float size) {
		float pixels = pixels();
		int drawn = Math.max(1, Math.round(size * pixels / 8)) * 8;
		Pixels at = pixels(centerX - drawn / pixels / 2, centerY - drawn / pixels / 2, drawn / pixels, drawn / pixels);
		inPixels(() -> PlayerFaceExtractor.extractRenderState(graphics, skin.body().texturePath(), at.x, at.y, drawn, hat, false, faded(0xFFFFFFFF)));
	}

	public void picture(Identifier texture, float x, float y, float size, int textureSize) {
		Pixels at = pixels(x, y, size, size);
		inPixels(() -> graphics.blit(RenderPipelines.GUI_TEXTURED, texture, at.x, at.y, 0, 0, at.width, at.height, textureSize, textureSize, textureSize, textureSize, faded(0xFFFFFFFF)));
	}
}
