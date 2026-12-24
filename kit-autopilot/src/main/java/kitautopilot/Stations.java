package kitautopilot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Blocks the player could right-click from where they stand. */
final class Stations {
	private Stations() {}

	/** Nearest first. Only blocks the player can see. */
	static List<BlockHitResult> inReach(Predicate<BlockState> block) {
		LocalPlayer player = Minecraft.getInstance().player;
		List<BlockHitResult> found = new ArrayList<>();
		int reach = (int) Math.ceil(player.blockInteractionRange()) + 1;
		BlockPos eyes = BlockPos.containing(player.getEyePosition());
		for (BlockPos pos : BlockPos.betweenClosed(eyes.offset(-reach, -reach, -reach), eyes.offset(reach, reach, reach))) {
			if (!block.test(player.level().getBlockState(pos))) continue;
			BlockHitResult hit = look(pos.immutable());
			if (hit != null) found.add(hit);
		}
		found.sort(Comparator.comparingDouble(hit -> hit.getLocation().distanceToSqr(player.getEyePosition())));
		return found;
	}

	/** Where the player's view meets this block, or null if it is out of reach or behind something. */
	static BlockHitResult look(BlockPos pos) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (!player.isWithinBlockInteractionRange(pos, 0)) return null;
		Vec3 eyes = player.getEyePosition();
		var shape = player.level().getBlockState(pos).getShape(player.level(), pos);
		if (shape.isEmpty()) return null;
		AABB box = shape.bounds().move(pos);
		for (Vec3 target : List.of(box.getCenter(), new Vec3(box.getCenter().x, box.maxY - 0.05, box.getCenter().z), new Vec3(box.getCenter().x, box.minY + 0.05, box.getCenter().z))) {
			Vec3 beyond = target.add(target.subtract(eyes).normalize().scale(0.5));
			BlockHitResult hit = player.level().clip(new ClipContext(eyes, beyond, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
			if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos) && hit.getLocation().distanceTo(eyes) <= player.blockInteractionRange()) return hit;
		}
		return null;
	}

	/** Right-clicks a block. */
	static boolean use(BlockHitResult hit) {
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		ItemStack held = player.getMainHandItem();
		if (!(client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit) instanceof InteractionResult.Success)) return false;
		player.swing(InteractionHand.MAIN_HAND, held.getInteractAnimation(), false);
		return true;
	}
}
