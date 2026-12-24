package sanadianhud;

import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

/** Colours and shapes that everything on the screen shares. */
public final class Style extends Group {
	private record Theme(String name, int from, int to) {}

	private static final String RAINBOW = "Rainbow";
	private static final List<Theme> THEMES = List.of(
			new Theme("Indigo", 0x5835FF, 0x8557FF),
			new Theme("Aurora", 0x5B8CFF, 0xB05CFF),
			new Theme("Crimson", 0xFF4D5E, 0xFF8A4C),
			new Theme("Emerald", 0x2EE59D, 0x17B3FF),
			new Theme("Amethyst", 0x9B74FF, 0xFF6EC7),
			new Theme("Gold", 0xFFC542, 0xFF7A3C),
			new Theme("Ice", 0x9BE8FF, 0x4DA3FF),
			new Theme("Sakura", 0xFF7FB0, 0xFFC2E2),
			new Theme("Toxic", 0xB6FF3C, 0x2EE59D),
			new Theme("Mono", 0xF2F4F8, 0x9AA3B2),
			new Theme(RAINBOW, 0, 0));
	private static final float RAINBOW_MILLIS = 8000;
	private static final float MOVING_MILLIS = 3000;

	/** The dark greys of everything that is not see-through, from the back to the front. */
	public static final int DEEP = 0xFF151517;
	public static final int WINDOW = 0xFF1B1F20;
	public static final int CARD = 0xFF232227;
	public static final int CARD_HOT = 0xFF2B2A30;
	public static final int FIELD = 0xFF383838;
	public static final int LINE = 0xFF404143;

	public static final int TEXT = 0xFFF4F4F4;
	public static final int DIM = 0xFF9C9CA0;
	/** Less important text on a see-through panel, where the sky may be behind it. */
	public static final int FAINT = 0xFFC6C6CC;
	public static final int GOOD = 0xFF4ADE80;
	public static final int MEDIUM = 0xFFFACC15;
	public static final int BAD = 0xFFFF6E6E;

	public final Option.Choice theme = choice("theme", "Theme", "The colours of everything that is highlighted", "Indigo", THEMES.stream().map(Theme::name).toArray(String[]::new));
	public final Option.Slider opacity = slider("opacity", "Background", "How dark the panels are", 0, 100, 38, "%");
	public final Option.Toggle blur = toggle("blur", "Blur", "The world behind a panel is blurred, like frosted glass", true);
	public final Option.Slider corners = slider("corners", "Round corners", "How round the panels are", 0, 10, 4, "");
	public final Option.Toggle border = toggle("border", "Border", "A thin line around panels", false);
	public final Option.Toggle glow = toggle("glow", "Glow", "A soft light around what is selected", true);
	public final Option.Toggle moving = toggle("moving", "Moving colours", "The two colours of the theme slowly flow through everything", true);
	public final Option.Toggle shadow = toggle("shadow", "Text shadow", "A soft shadow that keeps the lettering readable on a bright sky", true);
	public final Option.Choice font = choice("font", "Font", "The lettering of this mod's panels", "Modern", "Modern", "Minecraft");
	public final Option.Toggle everywhere = toggle("everywhere", "Modern font everywhere", "Chat, menus and tooltips use the same lettering. Signs and names in the world stay the same", true);
	public final Option.Toggle motion = toggle("motion", "Animations", "Things slide and fade instead of jumping", true);

	Style() {
		super("style", "Style", "Colours, corners and font of everything");
	}

	/** The highlight colour, from 0 to 1 along its gradient. */
	public int accent(float along) {
		if (theme.is(RAINBOW)) return Mth.hsvToArgb((Util.getMillis() % (long) RAINBOW_MILLIS / RAINBOW_MILLIS + along * 0.25F) % 1, 0.62F, 1, 255);
		Theme chosen = THEMES.get(theme.index());
		if (moving.on() && motion.on()) {
			float wave = (along + Util.getMillis() % (long) (2 * MOVING_MILLIS) / MOVING_MILLIS) % 2;
			along = Math.min(wave, 2 - wave);
		}
		return Colors.mix(0xFF000000 | chosen.from, 0xFF000000 | chosen.to, along);
	}

	/** The highlight colour for lettering on a see-through panel. */
	public int accentText(float along) {
		return Colors.mix(accent(along), 0xFFFFFFFF, 0.4F);
	}

	public static int accent(String themeName, float along) {
		return THEMES.stream().filter(theme -> theme.name.equals(themeName) && !themeName.equals(RAINBOW)).findFirst()
				.map(theme -> Colors.mix(0xFF000000 | theme.from, 0xFF000000 | theme.to, along))
				.orElseGet(() -> Mth.hsvToArgb(along * 0.9F, 0.62F, 1, 255));
	}

	/** Whether the game's own text gets the modern font too. */
	boolean everywhere() {
		return modernFont() && everywhere.on();
	}

	public boolean modernFont() {
		return font.is("Modern");
	}
}
