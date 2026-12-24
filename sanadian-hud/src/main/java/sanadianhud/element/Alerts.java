package sanadianhud.element;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Smooth;
import sanadianhud.Style;

/** Short warnings at the top of the screen. */
public final class Alerts extends Element {
	private static final float ROW = 18;
	private static final float GAP = 2;
	private static final int FADE_MILLIS = 300;
	private static final int MOST = 4;
	private static final int TICKS = 20;
	/** Effects that are this short from the start need no warning. */
	private static final int LONG_EFFECT = 45 * TICKS;
	private static final int TOO_HUNGRY_TO_SPRINT = 6;

	private static final class Alert {
		private final String about;
		private final Smooth slide = new Smooth(14);
		private ItemStack icon;
		private String text;
		private int color;
		private long shownAt;

		private Alert(String about) {
			this.about = about;
			slide.jump(1);
		}
	}

	private final Option.Toggle worn = toggle("worn", "Worn gear", "When armor, elytra or the tool in your hand is almost broken", true);
	private final Option.Slider part = slider("part", "Worn below", "How much is left when it warns you", 1, 50, 10, "%");
	private final Option.Toggle totems = toggle("totems", "Totems", "How many are left after one saved you", true);
	private final Option.Toggle full = toggle("full", "Full inventory", "When nothing more fits in your inventory", true);
	private final Option.Toggle effects = toggle("effects", "Ending effects", "When a potion runs out in 10 seconds", true);
	private final Option.Toggle hunger = toggle("hunger", "Hunger", "When you are too hungry to sprint", true);
	private final Option.Toggle sound = toggle("sound", "Sound", "A soft note with every warning", true);
	private final Option.Slider seconds = slider("seconds", "Shown for", "How long a warning stays", 1, 15, 4, " s");

	private final List<Alert> alerts = new ArrayList<>();
	private final Set<String> warned = new HashSet<>();
	private final Map<Holder<MobEffect>, Integer> longest = new HashMap<>();
	private boolean started;

	public Alerts() {
		super("alerts", "Alerts", "Short warnings: worn gear, last totem, full inventory, ending potions and hunger", Home.TOP, 1, true);
	}

	/** For a new world. */
	public void clear() {
		alerts.clear();
		warned.clear();
		longest.clear();
		started = false;
	}

	/** Call once per tick. */
	public void tick() {
		if (!on || client.player == null || !client.player.isAlive() || client.player.hasInfiniteMaterials() || client.player.isSpectator()) return;
		gear();
		Inventory inventory = client.player.getInventory();
		when("full", full.on() && inventory.getFreeSlot() < 0, new ItemStack(Items.CHEST), "Your inventory is full", Style.MEDIUM);
		when("hunger", hunger.on() && client.player.getFoodData().getFoodLevel() <= TOO_HUNGRY_TO_SPRINT, new ItemStack(Items.COOKED_BEEF), "Too hungry to sprint", Style.MEDIUM);
		effects();
		// What was already so when you joined is no news.
		started = true;
	}

	private void gear() {
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			ItemStack stack = client.player.getItemBySlot(slot);
			boolean matters = stack.isDamageableItem() && (slot.isArmor() || stack.has(DataComponents.TOOL) || stack.has(DataComponents.WEAPON) || stack.is(Items.SHIELD));
			int left = stack.getMaxDamage() - stack.getDamageValue();
			when("worn " + slot.getName(), worn.on() && matters && left <= stack.getMaxDamage() * part.value() / 100, stack, stack.getHoverName().getString() + " is almost broken, " + left + (left == 1 ? " use left" : " uses left"), Style.BAD);
		}
	}

	private void effects() {
		longest.keySet().removeIf(effect -> !client.player.hasEffect(effect));
		for (MobEffectInstance effect : client.player.getActiveEffects()) {
			int most = longest.merge(effect.getEffect(), effect.getDuration(), Math::max);
			String name = effect.getEffect().value().getDisplayName().getString();
			boolean ending = !effect.isInfiniteDuration() && !effect.isAmbient() && most >= LONG_EFFECT && effect.getDuration() <= 10 * TICKS;
			when("effect " + name, effects.on() && ending, new ItemStack(Items.POTION), name + " ends in 10 seconds", effect.getEffect().value().isBeneficial() ? Style.MEDIUM : Style.GOOD);
		}
	}

	/** Warns once, until it stops being so. */
	private void when(String about, boolean now, ItemStack icon, String text, int color) {
		if (!now) warned.remove(about);
		else if (warned.add(about) && started) show(about, icon, text, color);
	}

	/** A totem saved the player. */
	public void onTotem() {
		if (!on || !totems.on() || client.player == null) return;
		int left = client.player.getInventory().countItem(Items.TOTEM_OF_UNDYING);
		// The one that was used may still be counted.
		ItemStack hand = client.player.getMainHandItem().is(Items.TOTEM_OF_UNDYING) ? client.player.getMainHandItem() : client.player.getOffhandItem();
		if (hand.is(Items.TOTEM_OF_UNDYING)) left--;
		show("totem", new ItemStack(Items.TOTEM_OF_UNDYING), left <= 0 ? "That was your last totem" : left == 1 ? "1 totem left" : left + " totems left", left <= 1 ? Style.BAD : Style.MEDIUM);
	}

	private void show(String about, ItemStack icon, String text, int color) {
		Alert alert = alerts.stream().filter(there -> there.about.equals(about)).findFirst().orElse(null);
		if (alert == null) {
			alert = new Alert(about);
			alerts.add(alert);
			if (alerts.size() > MOST) alerts.removeFirst();
		}
		alert.icon = icon.copyWithCount(1);
		alert.text = text;
		alert.color = color;
		alert.shownAt = Util.getMillis();
		if (sound.on()) client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(), color == Style.BAD ? 0.8F : 1.2F, 0.5F));
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		long now = Util.getMillis();
		alerts.removeIf(alert -> now - alert.shownAt > seconds.value() * 1000L);
		if (alerts.isEmpty() && preview) {
			Alert example = new Alert("example");
			example.icon = new ItemStack(Items.TOTEM_OF_UNDYING);
			example.text = "2 totems left";
			example.color = Style.MEDIUM;
			example.shownAt = now;
			example.slide.jump(0);
			alerts.add(example);
		}
		width = 0;
		for (Alert alert : alerts) width = Math.max(width, rowWidth(canvas, alert));
		height = alerts.size() * (ROW + GAP) - GAP;
		return !alerts.isEmpty();
	}

	private static float rowWidth(Canvas canvas, Alert alert) {
		return 26 + canvas.width(Canvas.Type.MEDIUM, alert.text) + 7;
	}

	@Override
	protected void draw(Canvas canvas) {
		long now = Util.getMillis();
		float y = 0;
		for (Alert alert : alerts) {
			float in = alert.slide.to(0);
			float left = (seconds.value() * 1000F - (now - alert.shownAt)) / FADE_MILLIS;
			canvas.alpha = Math.clamp(Math.min(1 - in, left), 0F, 1F);
			float rowWidth = rowWidth(canvas, alert);
			canvas.push((width - rowWidth) / 2, y - 6 * in, 1);
			canvas.panel(0, 0, rowWidth, ROW);
			canvas.round(3, 4, 1.6F, ROW - 8, 0.8F, alert.color);
			if (canvas.alpha > 0.5F) canvas.item(alert.icon, 7, 1);
			canvas.text(Canvas.Type.MEDIUM, alert.text, 26, ROW / 2, Colors.mix(alert.color, 0xFFFFFFFF, 0.55F));
			canvas.pop();
			canvas.alpha = 1;
			y += ROW + GAP;
		}
	}
}
