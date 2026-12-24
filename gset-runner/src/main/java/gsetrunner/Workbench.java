package gsetrunner;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The workstations around the workshop and the XP farm. */
final class Workbench {
	enum Station {
		ANVIL("anvil", "minecraft:anvil", state -> state.is(BlockTags.ANVIL)),
		GRINDSTONE("grindstone", "minecraft:grindstone", state -> state.is(Blocks.GRINDSTONE)),
		SMITHING_TABLE("smithing table", "minecraft:smithing_table", state -> state.is(Blocks.SMITHING_TABLE)),
		CRAFTING_TABLE("crafting table", "minecraft:crafting_table", state -> state.is(Blocks.CRAFTING_TABLE)),
		FURNACE("furnace", "minecraft:furnace", state -> state.is(Blocks.BLAST_FURNACE) || state.is(Blocks.FURNACE) || state.is(Blocks.SMOKER)),
		BREWING_STAND("brewing stand", "minecraft:brewing_stand", state -> state.is(Blocks.BREWING_STAND));

		final String title;
		final String item;
		final Predicate<BlockState> block;

		Station(String title, String item, Predicate<BlockState> block) {
			this.title = title;
			this.item = item;
			this.block = block;
		}

		static Station of(String title) {
			for (Station station : values()) if (station.title.equals(title)) return station;
			throw new IllegalArgumentException(title);
		}
	}

	private static final int RANGE = 10;
	private static final int HEIGHT = 5;

	private final List<BlockPos> centers;
	/** Where the last one stood, so a new one can go there. */
	private final Map<Station, BlockPos> last = new HashMap<>();

	/** @param centers where to look, best first */
	Workbench(List<BlockPos> centers) {
		this.centers = centers;
	}

	/** A center that is too far away to see what stands there, or null. */
	BlockPos unseen() {
		Level level = Minecraft.getInstance().level;
		return centers.stream().filter(center -> !level.isLoaded(center)).findFirst().orElse(null);
	}

	/** The nearest one, or null. Those far away count as they were when last seen. */
	BlockPos find(Station station) {
		Level level = Minecraft.getInstance().level;
		BlockPos known = last.get(station);
		if (known != null && (!level.isLoaded(known) || station.block.test(level.getBlockState(known)))) return known;
		for (BlockPos center : centers) {
			if (!level.isLoaded(center)) continue;
			BlockPos found = null;
			for (BlockPos pos : BlockPos.betweenClosed(center.offset(-RANGE, -HEIGHT, -RANGE), center.offset(RANGE, HEIGHT, RANGE))) {
				if (station.block.test(level.getBlockState(pos)) && (found == null || pos.distSqr(center) < found.distSqr(center))) found = pos.immutable();
			}
			if (found == null) continue;
			last.put(station, found);
			return found;
		}
		return null;
	}

	/** Where a new one can go: where the last one stood, or a free spot in the workshop. */
	List<BlockPos> placesFor(Station station) {
		Level level = Minecraft.getInstance().level;
		List<BlockPos> places = new java.util.ArrayList<>();
		BlockPos old = last.get(station);
		if (old != null && level.getBlockState(old).canBeReplaced()) places.add(old);
		if (!centers.isEmpty()) places.addAll(Room.around(centers.getFirst(), 4).stream().sorted(Comparator.comparingDouble(pos -> pos.distSqr(centers.getFirst()))).limit(12).toList());
		return places;
	}

	BlockPos center() {
		return centers.isEmpty() ? null : centers.getFirst();
	}
}
