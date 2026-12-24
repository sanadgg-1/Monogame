package kittracker;

import kittracker.plan.Restock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.timeline.Timelines;

/** The time in the world the player is in. */
final class GameTime {
	private GameTime() {}

	static Restock.Time now() {
		ClientLevel level = Minecraft.getInstance().level;
		return level.registryAccess().get(Timelines.OVERWORLD_DAY)
				.map(timeline -> new Restock.Time(level.getGameTime(), timeline.value().getPeriodCount(level.clockManager()),
						(int) Math.floorMod(timeline.value().getCurrentTicks(level.clockManager()), (long) Restock.DAY)))
				.orElse(new Restock.Time(level.getGameTime(), 0, Restock.DAY / 4));
	}
}
