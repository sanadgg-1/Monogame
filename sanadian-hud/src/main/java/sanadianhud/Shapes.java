package sanadianhud;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** White textures of round corners, made for the exact size they are drawn at so they stay smooth. */
final class Shapes {
	private static final int SAMPLES = 4;
	private static final Map<String, Identifier> MADE = new HashMap<>();

	private Shapes() {}

	/** A filled circle with this radius. */
	static Identifier disc(int radius) {
		return MADE.computeIfAbsent("disc_" + radius, name -> make(name, 2 * radius, (x, y) -> inside(x, y, radius, radius)));
	}

	/** A circle that is only this thick at its edge. */
	static Identifier ring(int radius, int thickness) {
		return MADE.computeIfAbsent("ring_" + radius + "_" + thickness, name -> make(name, 2 * radius, (x, y) -> inside(x, y, radius, radius) - inside(x, y, radius, radius - thickness)));
	}

	/** Light around a circle that fades out over a distance. */
	static Identifier glow(int radius, int distance) {
		return MADE.computeIfAbsent("glow_" + radius + "_" + distance, name -> make(name, 2 * (radius + distance), (x, y) -> {
			double outside = Math.hypot(x - radius - distance, y - radius - distance) - radius;
			if (outside < 0 || outside > distance) return 0;
			double strength = 1 - outside / distance;
			return strength * strength;
		}));
	}

	private static double inside(double x, double y, double center, double radius) {
		return Math.hypot(x - center, y - center) <= radius ? 1 : 0;
	}

	private static Identifier make(String name, int size, DoubleBinaryOperator strength) {
		NativeImage image = new NativeImage(size, size, false);
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				double sum = 0;
				for (int sample = 0; sample < SAMPLES * SAMPLES; sample++) {
					sum += strength.applyAsDouble(x + (sample % SAMPLES + 0.5) / SAMPLES, y + (sample / SAMPLES + 0.5) / SAMPLES);
				}
				image.setPixel(x, y, (int) Math.round(sum / (SAMPLES * SAMPLES) * 255) << 24 | 0xFFFFFF);
			}
		}
		Identifier id = Identifier.fromNamespaceAndPath("sanadianhud", "shape/" + name);
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
		return id;
	}
}
