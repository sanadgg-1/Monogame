package sanadianhud.feature;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.SanadianHud;
import sanadianhud.Smooth;

/** The frame around the block you look at, in the colours of the theme. */
public final class BlockFrame extends Feature {
	/** A little larger than the block, so it does not flicker with its surface. */
	private static final double LARGER = 0.003;
	private static final double TOO_FAR = 6;

	private final Option.Slider width = slider("width", "Thickness", "How thick the lines are", 1, 10, 4, "");
	private final Option.Slider fill = slider("fill", "Fill", "Colours the whole block a little", 0, 60, 12, "%");
	private final Option.Toggle glide = toggle("glide", "Glide", "The frame slides to the next block", true);

	/** The low corner and the high corner of the frame. */
	private final Smooth[] sides = new Smooth[6];
	private final Smooth seen = new Smooth(22);
	/** What it was last around. */
	private VoxelShape shape;

	BlockFrame() {
		super("outline", "Block frame", "A coloured frame around the block you look at, instead of the thin black one", true);
		for (int i = 0; i < sides.length; i++) sides[i] = new Smooth(26);
	}

	@Override
	void register() {
		LevelExtractionEvents.END_EXTRACTION.register(context -> run(() -> draw(context)));
	}

	private void draw(LevelExtractionContext context) {
		BlockOutlineRenderState outline = context.levelState().blockOutlineRenderState;
		boolean there = outline != null && !outline.shape().isEmpty();
		if (there) {
			if (shape == null) seen.enter(0, 1);
			shape = outline.shape().move(outline.pos());
			// The game would draw its own black lines from this.
			context.levelState().blockOutlineRenderState = null;
		}
		float strength = seen.to(there ? 1 : 0);
		if (shape == null || strength <= 0.01F && !there) {
			shape = null;
			return;
		}
		AABB bounds = shape.bounds();
		int color = Colors.fade(SanadianHud.style().accent(0.5F), strength);
		int filled = fill.value() == 0 ? 0 : Colors.fade(color, fill.value() / 100F);
		AABB drawn = glide(bounds);
		if (!drawn.equals(bounds)) {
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

	/** Where the frame is on its way to a block. */
	private AABB glide(AABB to) {
		double[] goals = {to.minX, to.minY, to.minZ, to.maxX, to.maxY, to.maxZ};
		Vec3 from = new Vec3(sides[0].value() + sides[3].value(), sides[1].value() + sides[4].value(), sides[2].value() + sides[5].value()).scale(0.5);
		if (!glide.on() || from.distanceTo(to.getCenter()) > TOO_FAR) for (int i = 0; i < goals.length; i++) sides[i].jump(goals[i]);
		return new AABB(sides[0].glide(goals[0]), sides[1].glide(goals[1]), sides[2].glide(goals[2]), sides[3].glide(goals[3]), sides[4].glide(goals[4]), sides[5].glide(goals[5]));
	}
}
