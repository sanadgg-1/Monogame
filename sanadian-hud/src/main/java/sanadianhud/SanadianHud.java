package sanadianhud;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sanadianhud.element.Alerts;
import sanadianhud.element.Bars;
import sanadianhud.element.BossBars;
import sanadianhud.element.Compass;
import sanadianhud.element.Crosshair;
import sanadianhud.element.Effects;
import sanadianhud.element.Element;
import sanadianhud.element.Gear;
import sanadianhud.element.Hotbar;
import sanadianhud.element.Info;
import sanadianhud.element.Keys;
import sanadianhud.element.Layout;
import sanadianhud.element.Messages;
import sanadianhud.element.Pickups;
import sanadianhud.element.Sidebar;
import sanadianhud.element.Supplies;
import sanadianhud.element.TabList;
import sanadianhud.element.Target;
import sanadianhud.feature.Features;
import sanadianhud.gui.ArrangeScreen;
import sanadianhud.gui.SettingsScreen;

public final class SanadianHud implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("Sanadian HUD");
	private static final KeyMapping.Category KEYS = KeyMapping.Category.register(id("main"));
	private static SanadianHud instance;

	private final KeyMapping settingsKey = new KeyMapping("key.sanadianhud.settings", InputConstants.KEY_U, KEYS);
	private final Style style = new Style();
	private final Menus menus = new Menus();
	private final Chat chat = new Chat();
	private Features features;
	private List<Element> elements = List.of();
	private TabList tabList;

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("sanadianhud", path);
	}

	public static Style style() {
		return instance.style;
	}

	/** Null while the game is still starting. */
	public static Menus menus() {
		return instance == null ? null : instance.menus;
	}

	public static Chat chat() {
		return instance.chat;
	}

	public static Features features() {
		return instance.features;
	}

	public static List<Element> elements() {
		return instance.elements;
	}

	/** Everything that has settings, in the order it is listed. */
	public static List<Group> groups() {
		List<Group> groups = new ArrayList<>(List.of(instance.style, instance.menus, instance.chat));
		groups.addAll(instance.elements);
		groups.addAll(instance.features.all());
		return groups;
	}

	/** Called when a totem saved the player. */
	public static void onTotem() {
		instance.elements.stream().filter(Alerts.class::isInstance).forEach(alerts -> ((Alerts) alerts).onTotem());
	}

	public static boolean isSettingsKey(KeyEvent event) {
		return instance.settingsKey.matches(event);
	}

	public static void save() {
		Config.save(groups());
	}

	@Override
	public void onInitializeClient() {
		instance = this;
		Frost.register();
		Hotbar hotbar = new Hotbar();
		Bars bars = new Bars();
		tabList = new TabList();
		Compass compass = new Compass();
		BossBars bosses = new BossBars();
		Target target = new Target();
		Sidebar sidebar = new Sidebar();
		Effects effects = new Effects();
		Info info = new Info();
		Keys keys = new Keys();
		Gear gear = new Gear();
		Supplies supplies = new Supplies();
		Pickups pickups = new Pickups();
		Crosshair crosshair = new Crosshair();
		Messages messages = new Messages();
		Alerts alerts = new Alerts();
		elements = List.of(tabList, hotbar, bars, info, gear, supplies, effects, compass, bosses, target, alerts, sidebar, pickups, keys, crosshair, messages);
		KeyMappingHelper.registerKeyMapping(settingsKey);
		features = new Features(KEYS);
		Config.load(groups());
		features.register();

		HudElementRegistry.addFirst(id("layout"), (graphics, delta) -> layout(graphics));
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id("panels"), (graphics, delta) -> {
			for (Element element : List.of(info, keys, gear, supplies, compass, target, alerts, pickups)) draw(element, graphics, element::drawInPlace);
		});
		replace(VanillaHudElements.HOTBAR, hotbar, hotbar::drawInPlace);
		replace(VanillaHudElements.HEALTH_BAR, bars, bars::drawHealth);
		replace(VanillaHudElements.FOOD_BAR, bars, bars::drawFood);
		replace(VanillaHudElements.ARMOR_BAR, bars, bars::drawArmor);
		replace(VanillaHudElements.AIR_BAR, bars, bars::drawAir);
		replace(VanillaHudElements.MOUNT_HEALTH, bars, bars::drawMount);
		replace(VanillaHudElements.INFO_BAR, bars, bars::drawExperience);
		replace(VanillaHudElements.EXPERIENCE_LEVEL, bars, bars::drawLevel);
		replace(VanillaHudElements.MOB_EFFECTS, effects, effects::drawInPlace);
		replace(VanillaHudElements.BOSS_BAR, bosses, bosses::drawInPlace);
		replace(VanillaHudElements.SCOREBOARD, sidebar, sidebar::drawInPlace);
		replace(VanillaHudElements.PLAYER_LIST, tabList, tabList::drawList);
		replace(VanillaHudElements.HELD_ITEM_TOOLTIP, messages, messages::drawItemName);
		replace(VanillaHudElements.OVERLAY_MESSAGE, messages, messages::drawMessage);
		replace(VanillaHudElements.CROSSHAIR, crosshair, () -> crosshair.on && crosshair.canDraw(), crosshair::drawCrosshair);

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (settingsKey.consumeClick()) if (client.player != null) client.gui.setScreen(new SettingsScreen(style));
			pickups.tick();
			alerts.tick();
		});
		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> {
			ServerWatch.onJoin();
			supplies.clear();
			pickups.clear();
			alerts.clear();
			if (Config.isNew()) {
				save();
				client.gui.hud.getChat().addClientSystemMessage(Component.translatable("sanadianhud.welcome", settingsKey.getTranslatedKeyMessage()));
			}
		});
	}

	private static void replace(Identifier vanilla, Element element, Consumer<Canvas> draw) {
		replace(vanilla, element, () -> element.on, draw);
	}

	/** The game's own version is drawn while an element is off. */
	private static void replace(Identifier vanilla, Element element, BooleanSupplier on, Consumer<Canvas> draw) {
		HudElementRegistry.replaceElement(vanilla, original -> (graphics, delta) -> {
			if (!on.getAsBoolean() || !draw(element, graphics, draw)) original.extractRenderState(graphics, delta);
		});
	}

	/** An element that fails, for example because another mod changed the same part of the game, is switched off instead of closing the game. */
	private static boolean draw(Element element, GuiGraphicsExtractor graphics, Consumer<Canvas> draw) {
		try {
			draw.accept(Canvas.onWorld(graphics));
			return true;
		} catch (RuntimeException | LinkageError e) {
			LOGGER.error("{} does not work here and was switched off", element.name, e);
			element.on = false;
			return false;
		}
	}

	private void layout(GuiGraphicsExtractor graphics) {
		if (Minecraft.getInstance().player == null) return;
		Smooth.checkFrame();
		if (tabList.on) draw(tabList, graphics, tabList::prepare);
		Layout.update(new Canvas(graphics), elements, tabList, Minecraft.getInstance().gui.screen() instanceof ArrangeScreen);
	}
}
