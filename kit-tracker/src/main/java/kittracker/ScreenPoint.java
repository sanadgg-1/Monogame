package kittracker;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** Where a point in the world shows up on the screen, in interface pixels. */
public record ScreenPoint(double x, double y, boolean inFront) {
	public static ScreenPoint of(Minecraft client, Vec3 point) {
		Vec3 offset = point.subtract(client.gameRenderer.mainCamera().position());
		boolean inFront = client.gameRenderer.mainCamera().forwardVector().dot(offset.toVector3f()) > 0.05F;
		Vec3 projected = client.gameRenderer.projectPointToScreen(point);
		return new ScreenPoint((projected.x + 1) / 2 * client.getWindow().getGuiScaledWidth(), (1 - projected.y) / 2 * client.getWindow().getGuiScaledHeight(), inFront);
	}
}
