package sanadianhud.feature;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A spot in the world that the player wants to find again. */
public final class Place {
	private static final int NETHER_SCALE = 8;
	private static final String OVERWORLD = Level.OVERWORLD.identifier().toString();
	private static final String NETHER = Level.NETHER.identifier().toString();

	public String name;
	public int x;
	public int y;
	public int z;
	public String dimension;
	public int color;
	/** Where the player died. */
	public boolean death;
	public boolean hidden;

	Place(String name, BlockPos pos, String dimension, int color, boolean death) {
		this.name = name;
		x = pos.getX();
		y = pos.getY();
		z = pos.getZ();
		this.dimension = dimension;
		this.color = color;
		this.death = death;
	}

	/** Whether it is in this dimension, or on the other side of a Nether portal from it. */
	public boolean canReach(String from) {
		return dimension.equals(from) || from.equals(OVERWORLD) && dimension.equals(NETHER) || from.equals(NETHER) && dimension.equals(OVERWORLD);
	}

	/** Where to go for it in a dimension. One step in the Nether is eight in the Overworld. */
	public Vec3 in(String from) {
		if (dimension.equals(from)) return new Vec3(x + 0.5, y + 1, z + 0.5);
		double scale = from.equals(NETHER) ? 1.0 / NETHER_SCALE : NETHER_SCALE;
		return new Vec3((x + 0.5) * scale, y + 1, (z + 0.5) * scale);
	}

	/** Such as "Nether". */
	public String dimensionName() {
		return dimensionName(dimension);
	}

	static String dimensionName(String dimension) {
		String path = dimension.substring(dimension.indexOf(':') + 1).replace("the_", "").replace('_', ' ');
		return path.isEmpty() ? dimension : Character.toUpperCase(path.charAt(0)) + path.substring(1);
	}
}
