package sanadianhud.element;

import net.minecraft.client.gui.contextualbar.JumpableVehicleBar;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.food.FoodProperties;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Smooth;
import sanadianhud.Style;

/** Health, food, armor, air, the mount and experience. The game asks for each of them separately. */
public final class Bars extends Element {
	private static final int WIDTH = 182;
	private static final int BAR_WIDTH = 78;
	private static final int BAR_HEIGHT = 8;
	private static final float TOP_ROW = 4.5F;
	private static final float ROW = 15;
	private static final float EXPERIENCE = 22;
	private static final int ICON = 9;
	private static final int TRACK = 0xA00B0D12;
	private static final float FULL_FOOD = 20;

	private final Option.Toggle numbers = toggle("numbers", "Numbers", "The exact amount inside the bars", true);
	private final Option.Toggle warning = toggle("warning", "Low health warning", "Health glows red when it gets low", true);
	private final Option.Toggle preview = toggle("food", "Food preview", "Shows what the food in your hand would fill", true);

	private final Smooth health = new Smooth(16);
	private final Smooth lostHealth = new Smooth(4);
	private final Smooth absorption = new Smooth(16);
	private final Smooth food = new Smooth(12);
	private final Smooth air = new Smooth(12);
	private final Smooth mount = new Smooth(12);
	private final Smooth experience = new Smooth(10);
	private final Smooth saturation = new Smooth(12);
	private final Smooth armor = new Smooth(14);
	private final Smooth toughness = new Smooth(14);
	private final Smooth armorSeen = new Smooth(18);
	private final Smooth airSeen = new Smooth(18);
	private final Smooth jump = new Smooth(30);

	public Bars() {
		super("bars", "Health, food and XP", "Smooth bars for health, food, armor, air, your mount and experience", Home.BOTTOM, 1, true);
	}

	@Override
	protected float ownDistance() {
		return 26;
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		width = WIDTH;
		height = EXPERIENCE + 3;
		return true;
	}

	@Override
	protected void draw(Canvas canvas) {}

	private void at(Canvas canvas, Runnable part) {
		if (!shown()) return;
		canvas.push(x(), y(), wholeScale());
		part.run();
		canvas.pop();
	}

	public void drawHealth(Canvas canvas) {
		at(canvas, () -> {
			float max = client.player.getMaxHealth();
			float extra = client.player.getAbsorptionAmount();
			float now = client.player.getHealth();
			float total = max + Math.max(extra, absorption.value() < 0.05F ? 0 : absorption.value());
			float shownHealth = health.to(now);
			if (now > lostHealth.value()) lostHealth.jump(now);
			float lost = lostHealth.to(now);
			float shownExtra = absorption.to(extra);
			int from = 0xFFE5304B;
			int to = 0xFFFF6B6B;
			String icon = "full";
			if (client.player.hasEffect(MobEffects.POISON)) {
				from = 0xFF7A8F1E;
				to = 0xFFB5CC3A;
				icon = "poisoned_full";
			} else if (client.player.hasEffect(MobEffects.WITHER)) {
				from = 0xFF2B2B30;
				to = 0xFF5B5B66;
				icon = "withered_full";
			} else if (client.player.isFullyFrozen()) {
				from = 0xFF4DA3FF;
				to = 0xFFA6E3FF;
				icon = "frozen_full";
			}
			float left = ICON / 2F;
			float top = ROW - BAR_HEIGHT / 2F;
			float barWidth = BAR_WIDTH - left;
			boolean low = now + extra <= 0.3F * max;
			if (low && warning.on()) canvas.glow(left, top, barWidth, BAR_HEIGHT, BAR_HEIGHT / 2F, 5, Colors.fade(0xFFFF2A3C, 0.45F + 0.4F * Smooth.wave(1000)));
			canvas.bar(left, top, barWidth, BAR_HEIGHT, 0, 1, TRACK, TRACK);
			canvas.bar(left, top, barWidth, BAR_HEIGHT, shownHealth / total, lost / total, 0xC0FFFFFF, 0xC0FFFFFF);
			canvas.bar(left, top, barWidth, BAR_HEIGHT, 0, shownHealth / total, from, to);
			canvas.bar(left, top, barWidth, BAR_HEIGHT, shownHealth / total, (shownHealth + shownExtra) / total, 0xFFE0A417, 0xFFFFD75E);
			if (client.player.hasEffect(MobEffects.REGENERATION)) {
				float shine = Smooth.cycle(1200) * 1.3F - 0.15F;
				canvas.bar(left, top, barWidth, BAR_HEIGHT, Math.min(shownHealth / total, shine - 0.12F), Math.min(shownHealth / total, shine), 0x50FFFFFF, 0x50FFFFFF);
			}
			String hardcore = client.level.getLevelData().isHardcore() ? "hardcore_" : "";
			icon(canvas, "heart/container" + (hardcore.isEmpty() ? "" : "_hardcore"), ICON / 2F, ROW);
			icon(canvas, "heart/" + (icon.contains("_") ? icon.replace("_full", "_" + hardcore + "full") : hardcore + icon), ICON / 2F, ROW);
			number(canvas, amount(now) + (extra > 0 ? " +" + amount(extra) : ""), left + barWidth / 2 + 1, ROW);
		});
	}

	public void drawFood(Canvas canvas) {
		at(canvas, () -> {
			float now = client.player.getFoodData().getFoodLevel();
			float shown = food.to(now) / FULL_FOOD;
			float filled = saturation.to(Math.min(client.player.getFoodData().getSaturationLevel(), now)) / FULL_FOOD;
			boolean hungry = client.player.hasEffect(MobEffects.HUNGER);
			int inner = hungry ? 0xFF8FA33B : 0xFFFFB45C;
			int outer = hungry ? 0xFF5F7026 : 0xFFD9772B;
			float left = WIDTH - BAR_WIDTH;
			float top = ROW - BAR_HEIGHT / 2F;
			float barWidth = BAR_WIDTH - ICON / 2F;
			canvas.bar(left, top, barWidth, BAR_HEIGHT, 0, 1, TRACK, TRACK);
			FoodProperties held = client.player.getMainHandItem().get(DataComponents.FOOD);
			if (held == null) held = client.player.getOffhandItem().get(DataComponents.FOOD);
			if (held != null && preview.on() && now < FULL_FOOD) {
				float after = Math.min(1, (now + held.nutrition()) / FULL_FOOD);
				int light = Colors.fade(0xFFFFD9A0, 0.25F + 0.45F * Smooth.wave(1800));
				canvas.bar(left, top, barWidth, BAR_HEIGHT, 1 - after, 1 - shown, light, light);
			}
			canvas.bar(left, top, barWidth, BAR_HEIGHT, 1 - shown, 1, inner, outer);
			// Saturation is a brighter line along the bottom. Food only drops once it is used up.
			canvas.bar(left, top + BAR_HEIGHT - 2, barWidth, 2, 1 - filled, 1, 0xFFFFF0B8, 0xFFFFF0B8);
			icon(canvas, hungry ? "food_empty_hunger" : "food_empty", WIDTH - ICON / 2F, ROW);
			icon(canvas, hungry ? "food_full_hunger" : "food_full", WIDTH - ICON / 2F, ROW);
			number(canvas, amount(now), left + barWidth / 2 - 1, ROW);
		});
	}

	public void drawArmor(Canvas canvas) {
		int worn = client.player.getArmorValue();
		float seen = armorSeen.to(worn > 0 ? 1 : 0);
		float shown = armor.to(worn);
		float tough = toughness.to(Mth.floor(client.player.getAttributeValue(Attributes.ARMOR_TOUGHNESS)));
		if (seen <= 0) return;
		canvas.alpha = seen;
		at(canvas, () -> {
			float left = ICON / 2F;
			canvas.bar(left, TOP_ROW - 2.5F, BAR_WIDTH - left, 5, 0, 1, TRACK, TRACK);
			canvas.bar(left, TOP_ROW - 2.5F, BAR_WIDTH - left, 5, 0, shown / 20F, 0xFF7E8AA0, 0xFFD5DCE8);
			if (tough > 0) canvas.bar(left, TOP_ROW + 1.5F, BAR_WIDTH - left, 1, 0, tough / 20F, canvas.style.accent(0), canvas.style.accent(1));
			icon(canvas, "armor_full", ICON / 2F, TOP_ROW);
			number(canvas, String.valueOf(worn), left + (BAR_WIDTH - left) / 2 + 1, TOP_ROW);
		});
	}

	public void drawAir(Canvas canvas) {
		float max = client.player.getMaxAirSupply();
		float now = Math.clamp(client.player.getAirSupply(), 0, max);
		float shown = air.to(now / max);
		float seen = airSeen.to(client.player.isEyeInFluid(FluidTags.WATER) || now < max ? 1 : 0);
		if (seen <= 0) return;
		canvas.alpha = seen;
		at(canvas, () -> {
			float left = WIDTH - BAR_WIDTH;
			float barWidth = BAR_WIDTH - ICON / 2F;
			if (now < 0.25F * max) canvas.glow(left, TOP_ROW - 2.5F, barWidth, 5, 2.5F, 5, Colors.fade(0xFF4DA3FF, 0.4F + 0.4F * Smooth.wave(1000)));
			canvas.bar(left, TOP_ROW - 2.5F, barWidth, 5, 0, 1, TRACK, TRACK);
			canvas.bar(left, TOP_ROW - 2.5F, barWidth, 5, 1 - shown, 1, 0xFF9BE8FF, 0xFF3B8CFF);
			icon(canvas, "air", WIDTH - ICON / 2F, TOP_ROW);
			number(canvas, Mth.ceil(now / 20) + "s", left + barWidth / 2 - 1, TOP_ROW);
		});
	}

	/** Takes the place of food, as in the game itself. */
	public void drawMount(Canvas canvas) {
		if (!(client.player.getVehicle() instanceof LivingEntity vehicle) || !vehicle.showVehicleHealth()) return;
		at(canvas, () -> {
			float left = WIDTH - BAR_WIDTH;
			float top = ROW - BAR_HEIGHT / 2F;
			float barWidth = BAR_WIDTH - ICON / 2F;
			float shown = mount.to(vehicle.getHealth() / vehicle.getMaxHealth());
			canvas.bar(left, top, barWidth, BAR_HEIGHT, 0, 1, TRACK, TRACK);
			canvas.bar(left, top, barWidth, BAR_HEIGHT, 1 - shown, 1, 0xFFFFA36B, 0xFFE2622B);
			icon(canvas, "heart/vehicle_container", WIDTH - ICON / 2F, ROW);
			icon(canvas, "heart/vehicle_full", WIDTH - ICON / 2F, ROW);
			number(canvas, amount(vehicle.getHealth()) + " / " + amount(vehicle.getMaxHealth()), left + barWidth / 2 - 1, ROW);
		});
	}

	/** Experience, or how far a horse would jump. */
	public void drawExperience(Canvas canvas) {
		boolean jumping = client.gui.hud.contextualInfoBar.getSecond() instanceof JumpableVehicleBar;
		if (!jumping && !client.gameMode.hasExperience()) return;
		at(canvas, () -> {
			canvas.bar(0, EXPERIENCE, WIDTH, 3, 0, 1, TRACK, TRACK);
			if (jumping) {
				boolean resting = client.player.jumpableVehicle() != null && client.player.jumpableVehicle().getJumpCooldown() > 0;
				canvas.bar(0, EXPERIENCE, WIDTH, 3, 0, jump.to(resting ? 1 : client.player.getJumpRidingScale()), resting ? 0xFF6B7280 : 0xFFFFC542, resting ? 0xFF6B7280 : 0xFFFF5B3C);
			} else {
				float level = client.player.experienceLevel + client.player.experienceProgress;
				if (level < experience.value()) experience.jump(level);
				float shown = experience.to(level);
				canvas.bar(0, EXPERIENCE, WIDTH, 3, 0, shown - Mth.floor(shown), canvas.style.accent(0), canvas.style.accent(1));
			}
		});
	}

	public void drawLevel(Canvas canvas) {
		at(canvas, () -> canvas.centered(Canvas.Type.BOLD, net.minecraft.network.chat.Component.literal(String.valueOf(client.player.experienceLevel)), WIDTH / 2F, client.gameMode.canHurtPlayer() ? ROW : ROW + 2,
				Colors.mix(canvas.style.accent(0.5F), 0xFFFFFFFF, 0.35F), true));
	}

	private void number(Canvas canvas, String text, float center, float middle) {
		if (!numbers.on()) return;
		canvas.centered(Canvas.Type.SMALL, net.minecraft.network.chat.Component.literal(text), center + 0.4F, middle + 0.4F, 0xB0000000, false);
		canvas.centered(Canvas.Type.SMALL, net.minecraft.network.chat.Component.literal(text), center, middle, Style.TEXT, false);
	}

	private static void icon(Canvas canvas, String name, float centerX, float centerY) {
		canvas.sprite(Identifier.withDefaultNamespace("hud/" + name), centerX, centerY, ICON, ICON, 0xFFFFFFFF);
	}

	private static String amount(float value) {
		float half = Math.round(value * 2) / 2F;
		return half == (int) half ? String.valueOf((int) half) : String.valueOf(half);
	}
}
