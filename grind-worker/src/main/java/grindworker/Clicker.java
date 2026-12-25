package grindworker;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Clicks blocks and entities the way a player does: turn there, then click what is under the crosshair. */
public final class Clicker {
	public enum State { TURNING, CLICKED, HIDDEN }

	private final Minecraft client = Minecraft.getInstance();
	/** So long the crosshair has to stay on something that moves. */
	private static final int ON_TARGET = 3;

	private final Body body;
	/** What the crosshair was on in the last tick, and for how long. */
	private Entity aimed;
	private int aimedFor;
	private int aimedAt;

	Clicker(Body body) {
		this.body = body;
	}

	/** Looks at the block and clicks it once. */
	public State click(BlockPos pos) {
		return click(pos, null);
	}

	/** @param side the side to click, or null for any */
	public State click(BlockPos pos, Direction side) {
		LocalPlayer player = client.player;
		BlockHitResult seen = side == null ? Sight.see(player.getEyePosition(), pos) : see(player.getEyePosition(), pos, side);
		if (seen == null) return State.HIDDEN;
		body.look(seen.getLocation());
		BlockHitResult hit = Sight.crosshair();
		if (body.steadyFor() < 1 || hit == null || !hit.getBlockPos().equals(pos) || side != null && hit.getDirection() != side || player.isShiftKeyDown()) return State.TURNING;
		Walker.use(client, hit);
		return State.CLICKED;
	}

	/** Looks at a villager or something else and right-clicks it once. */
	public State click(Entity entity) {
		State state = aim(entity);
		if (state != State.CLICKED) return state;
		LocalPlayer player = client.player;
		if (player.isShiftKeyDown()) return State.TURNING;
		EntityHitResult hit = new EntityHitResult(entity);
		// The game only tells other mods about clicks of the real mouse.
		InteractionResult others = UseEntityCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND, entity, hit);
		if (others != InteractionResult.PASS) return State.CLICKED;
		if (client.gameMode.interact(player, entity, hit, InteractionHand.MAIN_HAND) instanceof InteractionResult.Success) {
			player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
		}
		return State.CLICKED;
	}

	/** Looks at a mob and hits it as soon as the weapon is ready again. It may be moving, so the view does not have to be still. */
	public State hit(Entity entity) {
		if (aim(entity) == State.HIDDEN) return State.HIDDEN;
		if (Sight.crosshairEntity() != entity) return State.TURNING;
		LocalPlayer player = client.player;
		ItemStack held = player.getMainHandItem();
		if (player.getAttackStrengthScale(0) < 1 || player.cannotAttackWithItem(held, 0)) return State.TURNING;
		client.gameMode.attack(player, entity);
		player.swing(InteractionHand.MAIN_HAND, held.getAttackAnimation(), false);
		player.connection.send(ServerboundPunchPacket.INSTANCE);
		return State.CLICKED;
	}

	/** Turns to it. @return CLICKED once it is under the crosshair */
	private State aim(Entity entity) {
		Vec3 spot = Sight.see(client.player.getEyePosition(), entity);
		if (spot == null) return State.HIDDEN;
		body.look(spot);
		int now = client.player.tickCount;
		boolean on = Sight.crosshairEntity() == entity;
		aimedFor = !on ? 0 : aimed == entity && now - aimedAt <= 1 ? aimedFor + 1 : 1;
		aimed = entity;
		aimedAt = now;
		// The view never comes to rest on somebody who walks around.
		return on && (body.steadyFor() >= 1 || aimedFor >= ON_TARGET) ? State.CLICKED : State.TURNING;
	}

	static BlockHitResult see(Vec3 eyes, BlockPos pos, Direction side) {
		for (Vec3 spot : Sight.spots(eyes, pos, side)) {
			BlockHitResult hit = Sight.toward(eyes, spot);
			if (hit != null && hit.getBlockPos().equals(pos) && hit.getDirection() == side) return hit;
		}
		return null;
	}
}
