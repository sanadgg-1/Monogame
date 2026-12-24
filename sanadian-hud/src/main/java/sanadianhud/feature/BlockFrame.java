package sanadianhud.feature;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.Util;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.SanadianHud;

/** The frame around the block you look at, in the colours of the theme. */
public final class BlockFrame extends Feature {
	/** A little larger than the block, so it does not flicker with its surface. */
	private static final double LARGER = 0.003;
	private static final double GLIDE_SPEED = 26;
	private static final double SAME = 0.01;
	private static final double TOO_FAR = 6;

	private final Option.Slider width = slider("width", "Thickness", "How thick the lines are", 1, 10, 4, "");
	private final Option.Slider fill = slider("fill", "Fill", "Colours the whole block a little", 0, 60, 12, "%");
	private final Option.Toggle glide = toggle("glide", "Glide", "The frame slides to the next block", true);

	private AABB drawn;
	private long lastFrame;

	BlockFrame() {
		super("outline", "Block frame", "A coloured frame around the block you look at, instead of the thin black one", true);
	}

	@Override
	void register() {
		LevelExtractionEvents.END_EXTRACTION.register(context -> run(() -> draw(context)));
	}

	private void draw(LevelExtractionContext context) {
		BlockOutlineRenderState outline = context.levelState().blockOutlineRenderState;
		if (outline == null || outline.shape().isEmpty()) {
			drawn = null;
			return;
		}
		// The game would draw its own black lines from this.
		context.levelState().blockOutlineRenderState = null;
		VoxelShape shape = outline.shape().move(outline.pos());
		AABB bounds = shape.bounds();
		int color = SanadianHud.style().accent(0.5F);
		int filled = fill.value() == 0 ? 0 : Colors.fade(color, fill.value() / 100F);
		if (glides(bounds)) {
			Gizmos.cuboid(drawn.inflate(LARGER), new GizmoStyle(color, width.value(), filled));
			return;
		}
		Vec3 middle = bounds.getCenter();
		shape.forAllEdges((x1, y1, z1, x2, y2, z2) -> Gizmos.line(outwards(x1, y1, z1, middle), outwards(x2, y2, z2, middle), color, width.value()));
		if (filled != 0) for (AABB box : shape.toAabbs()) Gizmos.cuboid(box.inflate(LARGER), GizmoStyle.fill(filled));
	}

	private static Vec3 outwards(double x, double y, double z, Vec3 middle) {
		return new Vec3(x + Math.signum(x - middle.x) * LARGER, y + Math.signum(y - middle.y) * LARGER, z + Math.signum(z - middle.z) * LARGER);
	}

	/** Moves the frame towards a block. Returns false when it is there. */
	private boolean glides(AABB to) {
		long now = Util.getMillis();
		double part = 1 - Math.exp(-Math.min(0.1, (now - lastFrame) / 1000.0) * GLIDE_SPEED);
		lastFrame = now;
		if (!glide.on() || !SanadianHud.style().motion.on() || drawn == null || drawn.getCenter().distanceTo(to.getCenter()) > TOO_FAR) {
			drawn = to;
			return false;
		}
		drawn = new AABB(near(drawn.minX, to.minX, part), near(drawn.minY, to.minY, part), near(drawn.minZ, to.minZ, part), near(drawn.maxX, to.maxX, part), near(drawn.maxY, to.maxY, part), near(drawn.maxZ, to.maxZ, part));
		return !drawn.equals(to);
	}

	private static double near(double from, double to, double part) {
		double next = from + (to - from) * part;
		return Math.abs(to - next) < SAME ? to : next;
	}
}
