package sanadianhud.feature;

import net.minecraft.core.Holder;
import net.minecraft.world.attribute.WeatherAttributes;
import net.minecraft.world.clock.ClockInstance;
import net.minecraft.world.clock.ClockManager;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.biome.Biome;
import sanadianhud.Option;

/** The sky the player wants to see. Only the picture changes: the game goes on with the server's time and weather. */
public final class Sky extends Feature {
	private static final String AS_IT_IS = "As it is";
	private static final String OWN = "Own time";
	private static final int DAY = 24000;
	private static final int HOUR = 1000;
	/** A day of the game begins at six in the morning. */
	private static final int BEGINS_AT = 6;

	private final Option.Choice time = choice("time", "Time of day", "What time it looks like", AS_IT_IS, AS_IT_IS, "Morning", "Noon", "Evening", "Night", OWN);
	private final Option.Slider hour = slider("hour", "Own time", "Used when the time of day is set to own time", 0, 23, 17, ":00");
	private final Option.Choice weather = choice("weather", "Weather", "What the weather looks like. Rain and thunder still work as the server says", AS_IT_IS, AS_IT_IS, "Clear", "Rain", "Thunder", "Snow");

	Sky() {
		super("sky", "Sky", "Your own time of day and weather. Only you see it", true);
	}

	@Override
	void register() {}

	private int hour() {
		return switch (time.chosen()) {
			case "Morning" -> 7;
			case "Noon" -> 12;
			case "Evening" -> 18;
			case "Night" -> 0;
			case OWN -> hour.value();
			default -> -1;
		};
	}

	/** The clock that sky, light and fog go by. The day stays, and with it the moon. */
	public ClockManager clock(ClockManager real) {
		return definition -> new Clock(real.getInstance(definition), definition);
	}

	private final class Clock implements ClockInstance {
		private final ClockInstance real;
		private final Holder<WorldClock> definition;

		Clock(ClockInstance real, Holder<WorldClock> definition) {
			this.real = real;
			this.definition = definition;
		}

		private boolean isOwn() {
			return on && !time.is(AS_IT_IS) && definition.is(WorldClocks.OVERWORLD);
		}

		@Override
		public long totalTicks() {
			long ticks = real.totalTicks();
			return isOwn() ? Math.floorDiv(ticks, DAY) * DAY + Math.floorMod(hour() - BEGINS_AT, 24) * HOUR : ticks;
		}

		@Override
		public float partialTick() {
			return isOwn() ? 0 : real.partialTick();
		}

		@Override
		public float rate() {
			return isOwn() ? 0 : real.rate();
		}

		@Override
		public boolean isPaused() {
			return isOwn() || real.isPaused();
		}
	}

	/** How much it rains or snows on the screen. */
	public float rain(float real) {
		return !on || weather.is(AS_IT_IS) ? real : weather.is("Clear") ? 0 : 1;
	}

	/** Snow falls everywhere if the player wants that. */
	public Biome.Precipitation kind(Biome.Precipitation real) {
		return on && weather.is("Snow") && real == Biome.Precipitation.RAIN ? Biome.Precipitation.SNOW : real;
	}

	/** What darkens the sky. */
	public WeatherAttributes.WeatherAccess weather(WeatherAttributes.WeatherAccess real) {
		return new WeatherAttributes.WeatherAccess() {
			@Override
			public float rainLevel() {
				return rain(real.rainLevel());
			}

			@Override
			public float thunderLevel() {
				return !on || weather.is(AS_IT_IS) ? real.thunderLevel() : weather.is("Thunder") ? 1 : 0;
			}
		};
	}
}
