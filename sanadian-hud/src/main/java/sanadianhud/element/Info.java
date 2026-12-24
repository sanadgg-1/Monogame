package sanadianhud.element;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.timeline.Timelines;
import sanadianhud.Canvas;
import sanadianhud.Option;
import sanadianhud.ServerWatch;
import sanadianhud.Style;

/** Lines of text about the game, the server and where you are. */
public final class Info extends Element {
	private static final float ROW = 10;
	private static final float LEFT = 8;
	private static final int TICKS_PER_DAY = 24000;
	private static final int NETHER_SCALE = 8;

	private record Line(String name, String value, int color) {}

	private final Option.Toggle fps = toggle("fps", "FPS", "Frames per second", true);
	private final Option.Toggle ping = toggle("ping", "Ping", "Your delay to the server", true);
	private final Option.Toggle tps = toggle("tps", "Server speed", "Ticks per second. 20 is full speed, less means the server lags", true);
	private final Option.Toggle position = toggle("position", "Coordinates", "Turn this off when you stream", true);
	private final Option.Toggle nether = toggle("nether", "Nether coordinates", "Where a portal here leads", false);
	private final Option.Toggle facing = toggle("facing", "Direction", "Which way you look", true);
	private final Option.Toggle biome = toggle("biome", "Biome", "The biome you stand in", true);
	private final Option.Toggle light = toggle("light", "Light", "The light at your feet. Monsters spawn where block light is 0", false);
	private final Option.Toggle speed = toggle("speed", "Speed", "Blocks per second", false);
	private final Option.Toggle day = toggle("day", "Game time", "The day and the time in the game", true);
	private final Option.Toggle clock = toggle("clock", "Clock", "The real time", false);
	private final Option.Toggle played = toggle("played", "Time played", "How long you have been on", false);

	private final List<Line> lines = new ArrayList<>();
	private float nameWidth;

	public Info() {
		super("info", "Info", "FPS, ping, coordinates, biome, time and more", Home.TOP_LEFT, 0.75F, true);
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		lines.clear();
		BlockPos feet = client.player.blockPosition();
		if (fps.on()) add("FPS", String.valueOf(client.getFps()), Style.TEXT);
		if (ping.on() && ServerWatch.ping() >= 0) add("Ping", ServerWatch.ping() + " ms", ServerWatch.pingColor(ServerWatch.ping()));
		if (tps.on() && ServerWatch.tps() >= 0) add("TPS", String.format("%.1f", ServerWatch.tps()), ServerWatch.tpsColor(ServerWatch.tps()));
		if (position.on()) add("XYZ", feet.getX() + "  " + feet.getY() + "  " + feet.getZ(), Style.TEXT);
		boolean inNether = client.level.dimension() == Level.NETHER;
		if (nether.on() && (inNether || client.level.dimension() == Level.OVERWORLD)) {
			int x = inNether ? feet.getX() * NETHER_SCALE : Math.floorDiv(feet.getX(), NETHER_SCALE);
			int z = inNether ? feet.getZ() * NETHER_SCALE : Math.floorDiv(feet.getZ(), NETHER_SCALE);
			add(inNether ? "Overworld" : "Nether", x + "  " + z, Style.TEXT);
		}
		if (facing.on()) add("Facing", direction(), Style.TEXT);
		if (biome.on()) client.level.getBiome(feet).unwrapKey().ifPresent(key -> add("Biome", Component.translatable(Util.makeDescriptionId("biome", key.identifier())).getString(), Style.TEXT));
		if (light.on()) {
			int block = client.level.getBrightness(LightLayer.BLOCK, feet);
			add("Light", block + " (" + client.level.getBrightness(LightLayer.SKY, feet) + " sky)", block == 0 ? Style.BAD : Style.TEXT);
		}
		if (speed.on()) add("Speed", String.format("%.1f m/s", speed()), Style.TEXT);
		if (day.on()) client.level.registryAccess().get(Timelines.OVERWORLD_DAY).ifPresent(timeline -> {
			long ticks = Math.floorMod(timeline.value().getCurrentTicks(client.level.clockManager()), (long) TICKS_PER_DAY);
			// The game's day starts at six in the morning.
			long minutes = (ticks * 60 / 1000 + 6 * 60) % (24 * 60);
			add("Day " + timeline.value().getPeriodCount(client.level.clockManager()), String.format("%02d:%02d", minutes / 60, minutes % 60), Style.TEXT);
		});
		if (clock.on()) add("Clock", LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")), Style.TEXT);
		if (played.on()) add("Played", ServerWatch.played(), Style.TEXT);

		nameWidth = 0;
		float valueWidth = 0;
		for (Line line : lines) {
			nameWidth = Math.max(nameWidth, canvas.width(Canvas.Type.MEDIUM, line.name));
			valueWidth = Math.max(valueWidth, canvas.width(Canvas.Type.MEDIUM, line.value));
		}
		width = LEFT + nameWidth + 7 + valueWidth + 6;
		height = 5 + lines.size() * ROW + 4;
		return !lines.isEmpty();
	}

	private void add(String name, String value, int color) {
		lines.add(new Line(name, value, color));
	}

	private String direction() {
		Direction direction = client.player.getDirection();
		String name = direction.getName();
		return Character.toUpperCase(name.charAt(0)) + name.substring(1) + switch (direction) {
			case NORTH -> " (-Z)";
			case SOUTH -> " (+Z)";
			case EAST -> " (+X)";
			case WEST -> " (-X)";
			default -> "";
		};
	}

	private double speed() {
		Vec3 now = client.player.position();
		return Math.sqrt(Mth.square(now.x - client.player.xo) + Mth.square(now.z - client.player.zo)) * 20;
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.panel(0, 0, width, height);
		canvas.round(3, 5, 1.5F, height - 10, 0.75F, canvas.style.accent(0), canvas.style.accent(1));
		float middle = 5 + ROW / 2;
		for (Line line : lines) {
			canvas.text(Canvas.Type.MEDIUM, line.name, LEFT, middle, Style.FAINT);
			canvas.text(Canvas.Type.MEDIUM, line.value, LEFT + nameWidth + 7, middle, line.color);
			middle += ROW;
		}
	}
}
