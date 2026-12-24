package sanadianhud.element;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Smooth;
import sanadianhud.Style;

/** Names the block or animal you look at. It leaves out the health of other players on purpose. */
public final class Target extends Element {
	private static final float ROW = 22;

	private final Option.Toggle blocks = toggle("blocks", "Blocks", "The name of the block, the pickaxe it needs and how far a crop has grown", true);
	private final Option.Toggle mobs = toggle("mobs", "Mobs", "The name and health of animals and monsters", true);

	private ItemStack icon = ItemStack.EMPTY;
	private Component title = Component.empty();
	private String detail = "";
	private int detailColor;
	private float health = -1;
	private final Smooth shownHealth = new Smooth(14);
	private final Smooth seen = new Smooth(20);
	private final Smooth wide = new Smooth(24);
	/** What the health belongs to. */
	private Entity healthOf;

	public Target() {
		super("target", "Looking at", "Names the block or mob you look at, with its health or how far it has grown", Home.TOP, 1, true);
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		boolean found = read();
		if (seen.to(found || preview ? 1 : 0) <= 0.01F) return false;
		// While it fades, it keeps showing what was there.
		if (!found && title.getString().isEmpty()) {
			icon = new ItemStack(Items.WHEAT);
			title = Component.literal("Wheat");
			detail = "Grown 71%";
			detailColor = Style.FAINT;
			health = -1;
		}
		width = wide.to((icon.isEmpty() ? 7 : 25) + Math.max(canvas.width(Canvas.Type.BOLD, title), Math.max(health >= 0 ? 60 : 0, canvas.width(Canvas.Type.SMALL, detail))) + 7);
		height = ROW;
		return true;
	}

	private boolean read() {
		HitResult hit = client.hitResult;
		if (client.gui.screen() != null && hit != null && !client.gui.screen().isInGameUi()) return false;
		if (hit instanceof EntityHitResult entity && mobs.on()) {
			forget();
			return entity(entity.getEntity());
		}
		if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK && blocks.on() && !client.level.getBlockState(block.getBlockPos()).isAir()) {
			forget();
			return block(block.getBlockPos());
		}
		return false;
	}

	private void forget() {
		icon = ItemStack.EMPTY;
		title = Component.empty();
		detail = "";
		detailColor = Style.FAINT;
		health = -1;
	}

	private boolean entity(Entity entity) {
		title = entity.getDisplayName();
		if (entity instanceof Player) {
			detail = "Player";
			return true;
		}
		if (!(entity instanceof LivingEntity living)) return true;
		health = living.getHealth() / living.getMaxHealth();
		if (healthOf != living) shownHealth.jump(health);
		healthOf = living;
		detail = number(living.getHealth()) + " / " + number(living.getMaxHealth());
		if (living instanceof AbstractHorse horse) {
			// The same formulas the game uses to turn its numbers into blocks.
			double jump = horse.getAttributeValue(Attributes.JUMP_STRENGTH);
			detail += String.format("   %.1f m/s   jumps %.1f", horse.getAttributeValue(Attributes.MOVEMENT_SPEED) * 42.16, -0.1817584952 * jump * jump * jump + 3.689713992 * jump * jump + 2.128599134 * jump - 0.343930367);
		} else if (living instanceof Villager villager) {
			String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(villager.getVillagerData().profession().value()).getPath();
			if (!job.equals("none") && !job.equals("nitwit")) detail += "   level " + villager.getVillagerData().level();
		} else if (living.isBaby()) {
			detail += "   baby";
		}
		return true;
	}

	private boolean block(BlockPos pos) {
		BlockState state = client.level.getBlockState(pos);
		icon = state.getCloneItemStack(client.level, pos, false);
		title = state.getBlock().getName();
		if (state.getBlock() instanceof CropBlock crop) {
			grown(crop.getAge(state), crop.getMaxAge());
		} else if (state.getBlock() instanceof NetherWartBlock) {
			grown(state.getValue(NetherWartBlock.AGE), NetherWartBlock.MAX_AGE);
		} else if (state.getBlock() instanceof BeehiveBlock) {
			int honey = state.getValue(BeehiveBlock.HONEY_LEVEL);
			detail = "Honey " + honey + " of " + BeehiveBlock.MAX_HONEY_LEVELS;
			detailColor = honey == BeehiveBlock.MAX_HONEY_LEVELS ? Style.GOOD : Style.FAINT;
		} else if (state.hasProperty(BlockStateProperties.POWER)) {
			detail = "Power " + state.getValue(BlockStateProperties.POWER);
		} else if (state.hasProperty(BlockStateProperties.DELAY)) {
			detail = "Delay " + state.getValue(BlockStateProperties.DELAY);
		} else if (state.getDestroySpeed(client.level, pos) < 0) {
			detail = "Unbreakable";
		} else if (!client.player.hasCorrectToolForDrops(state) && !tool(state).isEmpty()) {
			detail = "Needs " + tool(state) + " pickaxe or better";
			detailColor = Style.BAD;
		}
		return !title.getString().isEmpty();
	}

	private void grown(int age, int most) {
		detail = age >= most ? "Fully grown" : "Grown " + 100 * age / most + "%";
		detailColor = age >= most ? Style.GOOD : Style.FAINT;
	}

	private static String tool(BlockState state) {
		return state.is(BlockTags.NEEDS_DIAMOND_TOOL) ? "a diamond" : state.is(BlockTags.NEEDS_IRON_TOOL) ? "an iron" : state.is(BlockTags.NEEDS_STONE_TOOL) ? "a stone" : "";
	}

	private static String number(float value) {
		return value == (int) value ? String.valueOf((int) value) : String.format("%.1f", value);
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.alpha = seen.value();
		canvas.panel(0, 0, width, height);
		canvas.graphics.enableScissor(0, 0, Math.round(width), (int) height);
		float x = 7;
		if (!icon.isEmpty()) {
			canvas.item(icon, 5, 3);
			x = 25;
		}
		boolean two = !detail.isEmpty();
		canvas.text(Canvas.Type.BOLD, title, x, two ? 7.5F : ROW / 2, Style.TEXT);
		if (health >= 0) {
			float shown = shownHealth.to(health);
			float inner = width - x - 7;
			canvas.text(Canvas.Type.SMALL, detail, x, 15, detailColor);
			canvas.bar(x, ROW - 3, inner, 1.5F, 0, 1, 0x50000000, 0x50000000);
			canvas.bar(x, ROW - 3, inner, 1.5F, 0, shown, Colors.health(health), Colors.health(health));
		} else if (two) {
			canvas.text(Canvas.Type.SMALL, detail, x, 15.5F, detailColor);
		}
		canvas.graphics.disableScissor();
	}
}
