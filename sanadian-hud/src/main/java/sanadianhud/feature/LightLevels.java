package sanadianhud.feature;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import sanadianhud.Option;

/** Marks where monsters can appear. */
public final class LightLevels extends Feature {
	private static final int ALWAYS = 0xE0FF5A5A;
	private static final int AT_NIGHT = 0xC8FACC15;
	private static final int REFRESH_TICKS = 10;
	private static final int BELOW = 8;
	private static final int ABOVE = 4;
	/** With this much light from the sky, monsters come only at night. */
	private static final int DAYLIGHT = 8;
	private static final double EDGE = 0.25;
	private static final double OVER_GROUND = 0.03;

	private record Mark(BlockPos pos, int color) {}

	private final Option.Slider range = slider("range", "Range", "How far around you it looks", 6, 24, 14, " blocks");

	private final KeyMapping key;
	private boolean showing;
	private List<Mark> marks = List.of();

	LightLevels(KeyMapping key) {
		super("light", "Light levels", "Press F7 to mark every block where monsters can appear: red for always, yellow for only at night", true);
		this.key = key;
	}

	@Override
	void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (key.consumeClick()) {
				if (!on || client.player == null) continue;
				showing = !showing;
				client.player.sendOverlayMessage(Component.literal(showing ? "Light levels: red is dark, yellow is dark at night" : "Light levels off"));
				if (!showing) marks = List.of();
			}
			if (client.level == null) marks = List.of();
			else if (showing && (client.level.getGameTime() % REFRESH_TICKS == 0 || marks.isEmpty())) run(() -> marks = look(client.level));
		});
		LevelExtractionEvents.END_EXTRACTION.register(context -> {
			if (showing) run(this::draw);
		});
	}

	private List<Mark> look(ClientLevel level) {
		List<Mark> found = new ArrayList<>();
		BlockPos center = client.player.blockPosition();
		int around = range.value();
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-around, -BELOW, -around), center.offset(around, ABOVE, around))) {
			BlockState state = level.getBlockState(pos);
			if (!state.getCollisionShape(level, pos).isEmpty() || !state.getFluidState().isEmpty()) continue;
			BlockPos ground = pos.below();
			if (!level.getBlockState(ground).isValidSpawn(level, ground, EntityTypes.ZOMBIE) || level.getBrightness(LightLayer.BLOCK, pos) > 0) continue;
			if (!level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) continue;
			found.add(new Mark(pos.immutable(), level.getBrightness(LightLayer.SKY, pos) >= DAYLIGHT ? AT_NIGHT : ALWAYS));
		}
		return found;
	}

	private void draw() {
		for (Mark mark : marks) {
			double x = mark.pos.getX();
			double y = mark.pos.getY() + OVER_GROUND;
			double z = mark.pos.getZ();
			Gizmos.line(new Vec3(x + EDGE, y, z + EDGE), new Vec3(x + 1 - EDGE, y, z + 1 - EDGE), mark.color);
			Gizmos.line(new Vec3(x + 1 - EDGE, y, z + EDGE), new Vec3(x + EDGE, y, z + 1 - EDGE), mark.color);
		}
	}
}
