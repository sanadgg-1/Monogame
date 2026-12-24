package sanadianhud.element;

import com.google.common.collect.Ordering;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Hud;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import sanadianhud.Canvas;
import sanadianhud.Colors;
import sanadianhud.Option;
import sanadianhud.Smooth;
import sanadianhud.Style;

/** Potion effects with their level and how long they last. */
public final class Effects extends Element {
	private static final float ROW = 17;
	private static final int PICTURE = 18;
	private static final int ENDING_TICKS = 200;
	private static final String[] LEVELS = {"", " II", " III", " IV", " V", " VI", " VII", " VIII", " IX", " X"};

	private record Row(Holder<MobEffect> effect, String name, String time, float left, boolean ending, boolean good) {}

	private final Option.Toggle names = toggle("names", "Names", "The name and level beside the picture", true);
	private final Rows<Row> rows = new Rows<>(Row::effect);
	private final Smooth wide = new Smooth(20);
	/** The longest time seen for each effect, for the line under it. */
	private final Map<Holder<MobEffect>, Integer> longest = new HashMap<>();

	public Effects() {
		super("effects", "Potion effects", "Every effect with its level and time left", Home.TOP_RIGHT, 0.75F, true);
	}

	@Override
	public boolean measure(Canvas canvas, boolean preview) {
		if (client.gui.screen() != null && client.gui.screen().showsActiveEffects()) return false;
		List<Row> now = new ArrayList<>();
		for (MobEffectInstance effect : Ordering.natural().reverse().sortedCopy(client.player.getActiveEffects())) if (effect.showIcon()) now.add(row(effect));
		longest.keySet().removeIf(effect -> !client.player.hasEffect(effect));
		if (now.isEmpty() && preview) {
			now.add(row(new MobEffectInstance(MobEffects.STRENGTH, 1800, 1)));
			now.add(row(new MobEffectInstance(MobEffects.SPEED, 1200, 1)));
		}
		rows.update(now);
		float widest = 0;
		for (Rows.Row<Row> shown : rows.all()) {
			Row row = shown.content();
			widest = Math.max(widest, 24 + canvas.width(Canvas.Type.MEDIUM, row.time) + (names.on() ? canvas.width(Canvas.Type.MEDIUM, row.name) + 8 : 0));
		}
		width = wide.to(widest);
		height = Math.max(1, rows.count()) * (ROW + 2) - 2;
		return !rows.isEmpty();
	}

	private Row row(MobEffectInstance effect) {
		int ticks = effect.getDuration();
		int most = effect.isInfiniteDuration() ? 1 : longest.merge(effect.getEffect(), ticks, Math::max);
		int amplifier = effect.getAmplifier();
		String name = effect.getEffect().value().getDisplayName().getString() + (amplifier >= 0 && amplifier < LEVELS.length ? LEVELS[amplifier] : " " + (amplifier + 1));
		return new Row(effect.getEffect(), name, effect.isInfiniteDuration() ? "∞" : time(ticks), effect.isInfiniteDuration() ? 1 : (float) ticks / most, effect.endsWithin(ENDING_TICKS), effect.getEffect().value().isBeneficial());
	}

	private static String time(int ticks) {
		int seconds = Mth.ceil(ticks / 20F);
		return seconds >= 3600 ? String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60) : String.format("%d:%02d", seconds / 60, seconds % 60);
	}

	@Override
	protected void draw(Canvas canvas) {
		for (Rows.Row<Row> shown : rows.all()) {
			Row row = shown.content();
			canvas.alpha = shown.seen();
			canvas.pushWhole(0, shown.place() * (ROW + 2), 1);
			float y = 0;
			canvas.panel(0, y, width, ROW);
			float blink = row.ending ? 0.1F + 0.9F * Smooth.wave(700) : 1;
			canvas.sprite(Hud.getMobEffectSprite(row.effect), 10, y + ROW / 2 - 0.5F, PICTURE, 13, Colors.fade(0xFFFFFFFF, blink));
			float middle = y + ROW / 2 - 0.5F;
			if (names.on()) canvas.text(Canvas.Type.MEDIUM, row.name, 20, middle, row.good ? Style.TEXT : 0xFFFF9A9A);
			canvas.right(Canvas.Type.MEDIUM, row.time, width - 5, middle, row.ending ? Style.BAD : Style.FAINT);
			int from = row.good ? canvas.style.accent(0) : 0xFFFF4D5E;
			int to = row.good ? canvas.style.accent(1) : 0xFFFF8A4C;
			canvas.bar(4, y + ROW - 2, width - 8, 1, 0, row.left, from, to);
			canvas.pop();
			canvas.alpha = 1;
		}
	}
}
