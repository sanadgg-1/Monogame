package sanadianhud.feature;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.SanadianHud;
import sanadianhud.Style;
import sanadianhud.gui.PlacesScreen;

/** Spots in the world with a name, and where the player died. They are kept for every world and server. */
public final class Places extends Feature {
	public static final List<Integer> COLORS = List.of(0xFF8557FF, 0xFF4DA3FF, 0xFF2EE59D, 0xFFFACC15, 0xFFFF8A4C, 0xFFFF6EC7, 0xFFF2F4F8);
	private static final int DEATH_COLOR = 0xFFFF6E6E;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("sanadianhud-places.json");
	private static final int MOST_DEATHS = 3;
	private static final double ARRIVED = 4;
	private static final double FADES_WITHIN = 6;
	/** How close to the middle of the screen something is looked at, in interface pixels. */
	private static final double LOOKED_AT = 34;
	private static final String ANY_DISTANCE = "Any distance";

	private final Option.Toggle deaths = toggle("deaths", "Death points", "Marks where you died, writes it in chat, and forgets it when you get there", true);
	private final Option.Toggle portals = toggle("portals", "Through portals", "In the Nether, spots of the Overworld show where to go in the Nether, and the other way round", true);
	private final Option.Choice furthest = choice("furthest", "Show up to", "Spots further away are not shown", ANY_DISTANCE, "250 blocks", "1000 blocks", "5000 blocks", ANY_DISTANCE);

	private final KeyMapping key;
	private final Map<String, List<Place>> worlds = new HashMap<>();
	private String world = "";
	private boolean dead;

	Places(KeyMapping key) {
		super("places", "Waypoints", "Press Y to save where you are and to see your list. Spots show on the screen with their distance", true);
		this.key = key;
	}

	@Override
	void register() {
		read();
		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> {
			world = worldKey();
			dead = false;
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (key.consumeClick()) if (on && client.player != null) client.gui.setScreen(new PlacesScreen(this));
			if (client.player != null && client.level != null) run(this::tick);
		});
		HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("sanadianhud", "places"), (graphics, delta) -> {
			if (client.player != null && client.level != null) run(() -> draw(graphics));
		});
	}

	public boolean isKey(KeyEvent event) {
		return key.matches(event);
	}

	private String worldKey() {
		if (client.getSingleplayerServer() != null) return "world " + client.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
		ServerData server = client.getCurrentServer();
		return "server " + (server == null ? "unknown" : server.ip);
	}

	/** The spots of this world, the newest first. */
	public List<Place> here() {
		return worlds.computeIfAbsent(world, name -> new ArrayList<>());
	}

	/** The spots of this dimension for other mods, the newest first. */
	Map<String, BlockPos> byName() {
		Map<String, BlockPos> spots = new LinkedHashMap<>();
		if (on && client.level != null) for (Place place : here()) if (place.dimension.equals(dimension())) spots.putIfAbsent(place.name, new BlockPos(place.x, place.y, place.z));
		return spots;
	}

	public String dimension() {
		return client.level.dimension().identifier().toString();
	}

	public void add(String name) {
		int number = here().size() + 1;
		here().addFirst(new Place(name.isBlank() ? "Spot " + number : name.strip(), client.player.blockPosition(), dimension(), COLORS.get(here().size() % COLORS.size()), false));
		write();
	}

	private void tick() {
		boolean isDead = client.player.isDeadOrDying();
		if (isDead && !dead && deaths.on()) died();
		dead = isDead;
		if (isDead) return;
		String dimension = dimension();
		if (here().removeIf(place -> place.death && place.dimension.equals(dimension) && place.in(dimension).distanceTo(client.player.position()) < ARRIVED)) write();
	}

	private void died() {
		BlockPos pos = client.player.blockPosition();
		here().addFirst(new Place("Death", pos, dimension(), DEATH_COLOR, true));
		List<Place> old = here().stream().filter(place -> place.death).skip(MOST_DEATHS).toList();
		here().removeAll(old);
		write();
		client.gui.hud.getChat().addClientSystemMessage(Component.literal("You died at " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " in the " + Place.dimensionName(dimension())));
	}

	// On the screen

	private double mostDistance() {
		return furthest.is(ANY_DISTANCE) ? Double.MAX_VALUE : Double.parseDouble(furthest.chosen().split(" ")[0]);
	}

	private void draw(GuiGraphicsExtractor graphics) {
		if (here().isEmpty() || client.gui.screen() instanceof PlacesScreen) return;
		String dimension = dimension();
		Canvas canvas = Canvas.onWorld(graphics);
		Vec3 eye = client.gameRenderer.mainCamera().position();
		record Shown(Place place, Vec3 at, double distance) {}
		// The nearest one is drawn last, on top.
		Stream<Shown> shown = here().stream()
				.filter(place -> !place.hidden && (place.dimension.equals(dimension) || portals.on() && place.canReach(dimension)))
				.map(place -> new Shown(place, place.in(dimension), place.in(dimension).distanceTo(eye)))
				.filter(one -> one.distance <= mostDistance())
				.sorted((one, other) -> Double.compare(other.distance, one.distance));
		for (Shown one : shown.toList()) mark(canvas, one.place, one.at, one.distance, !one.place.dimension.equals(dimension));
	}

	private void mark(Canvas canvas, Place place, Vec3 at, double distance, boolean elsewhere) {
		ScreenPoint point = ScreenPoint.of(client, at);
		if (!point.inFront()) return;
		float x = canvas.whole((float) point.x());
		float y = canvas.whole((float) point.y());
		double fromMiddle = Math.hypot(x - canvas.graphics.guiWidth() / 2.0, y - canvas.graphics.guiHeight() / 2.0);
		float look = (float) Math.clamp(1.6 - fromMiddle / LOOKED_AT, 0, 1);
		canvas.alpha = (float) Math.clamp(distance / FADES_WITHIN - 0.3, 0, 1) * (0.65F + 0.35F * look);
		if (canvas.alpha <= 0.03F) return;
		canvas.round(x - 3.5F, y - 3.5F, 7, 7, 3.5F, 0xB0101012);
		canvas.round(x - 2.5F, y - 2.5F, 5, 5, 2.5F, place.color);
		String far = distance >= 1000 ? String.format("%.1f km", distance / 1000) : Math.round(distance) + " m";
		canvas.centered(Canvas.Type.SMALL, far, x, y + 9, Style.TEXT);
		// The game leaves out text that is almost clear, so the plate behind it goes at the same time.
		if (canvas.alpha * look > 0.15F) {
			canvas.alpha *= look;
			String name = place.name + (elsewhere ? " (" + place.dimensionName() + ")" : "");
			float width = canvas.width(Canvas.Type.MEDIUM, name) + 10;
			canvas.round(x - width / 2, y - 19, width, 12, 3, 0x90101012);
			canvas.centered(Canvas.Type.MEDIUM, name, x, y - 13, Colors.mix(place.color, 0xFFFFFFFF, 0.6F));
		}
		canvas.alpha = 1;
	}

	// Saving

	private void read() {
		if (!Files.exists(FILE)) return;
		try {
			Map<String, List<Place>> saved = GSON.fromJson(Files.readString(FILE), new TypeToken<Map<String, List<Place>>>() {}.getType());
			if (saved == null) return;
			saved.forEach((name, places) -> worlds.put(name, new ArrayList<>(places.stream().filter(place -> place != null && place.name != null && place.dimension != null).toList())));
		} catch (IOException | RuntimeException e) {
			SanadianHud.LOGGER.warn("Could not read {}", FILE, e);
		}
	}

	public void write() {
		try {
			Files.createDirectories(FILE.getParent());
			Path unfinished = FILE.resolveSibling(FILE.getFileName() + ".new");
			Files.writeString(unfinished, GSON.toJson(worlds));
			Files.move(unfinished, FILE, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			SanadianHud.LOGGER.error("Could not save {}", FILE, e);
		}
	}
}
