package sanadianhud;

import com.google.common.collect.MapMaker;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.item.component.ResolvableProfile;

/** Small additions to the game's own chat. */
public final class Chat extends Group {
	private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.*]{2,17}");
	/** A name further into a message is part of what is said. */
	private static final int NAME_BEFORE = 60;
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
	private static final String WHISPER = "commands.message.display.incoming";
	private static final int VANILLA_MEMORY = 100;
	private static final int LONG_MEMORY = 2000;
	private static final String COPIED = "Copied";
	private static final int COPIED_MILLIS = 1200;

	private final Option.Toggle heads = toggle("heads", "Player heads", "The face of the player in front of the message", true);
	private final Option.Toggle times = toggle("times", "Time", "When the message came, such as 18:42", false);
	private final Option.Toggle repeats = toggle("repeats", "Stack repeats", "The same message again becomes one line with a count", true);
	private final Option.Toggle mentions = toggle("mentions", "Mentions", "A coloured mark and a soft sound when someone writes your name or whispers to you", true);
	private final Option.Toggle memory = toggle("memory", "Long memory", "Scroll back through 2000 lines instead of 100", true);
	private final Option.Toggle slide = toggle("slide", "Smooth chat", "New messages push the others up, and the mouse wheel rolls through the chat", true);
	private final Option.Toggle copy = toggle("copy", "Copy with right-click", "Right-click a message to copy it, without the time and face in front", true);

	/** What a message said before anything was added. */
	private final Map<Component, String> originals = new MapMaker().weakKeys().makeMap();
	private long copiedAt;
	private double copiedX;
	private double copiedY;
	private String lastText = "";
	private Component lastShown;
	private int lastCount;
	private final Smooth offset = new Smooth(18);

	Chat() {
		super("chat", "Chat", "Additions to the chat");
	}

	/** What to show for a message, the mark beside it, and how many lines of the same message it takes the place of. */
	public record Shown(Component content, GuiMessageTag tag, int removedLines) {}

	/**
	 * @param messages every message the chat remembers, newest first
	 * @param lines the same messages cut into lines, newest first
	 */
	public Shown receive(Component message, GuiMessageTag tag, List<GuiMessage> messages, List<GuiMessage.Line> lines) {
		String text = message.getString();
		PlayerInfo sender = heads.on() || mentions.on() ? sender(text) : null;
		MutableComponent content = Component.empty();
		if (times.on()) content.append(Component.literal(LocalTime.now().format(TIME) + " ").withStyle(ChatFormatting.DARK_GRAY));
		if (heads.on() && sender != null) content.append(Component.object(new PlayerSprite(ResolvableProfile.createResolved(sender.getProfile()), sender.showHat()))).append(" ");
		content.append(message);

		boolean again = repeats.on() && !text.isBlank() && text.equals(lastText) && !messages.isEmpty() && messages.getFirst().content() == lastShown;
		int linesBefore = lines.size();
		if (again) {
			messages.removeFirst();
			while (!lines.isEmpty() && lines.getFirst().parent().content() == lastShown) lines.removeFirst();
			content.append(Component.literal(" (x" + ++lastCount + ")").withStyle(ChatFormatting.GRAY));
		} else {
			lastCount = 1;
		}
		int removedLines = linesBefore - lines.size();
		lastText = text;
		lastShown = content;
		originals.put(content, ChatFormatting.stripFormatting(text));

		if (mentions.on() && mentionsMe(message, text, sender)) {
			tag = new GuiMessageTag(SanadianHud.style().accent(0.4F) & 0xFFFFFF, null, Component.literal("This is about you"), "Mention");
			if (!again) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.6F, 0.35F));
		}
		return new Shown(content, tag, removedLines);
	}

	/** The first player on the server that a message names. */
	private static PlayerInfo sender(String text) {
		Minecraft client = Minecraft.getInstance();
		if (client.getConnection() == null) return null;
		Map<String, PlayerInfo> online = new HashMap<>();
		for (PlayerInfo player : client.getConnection().getOnlinePlayers()) online.put(player.getProfile().name(), player);
		Matcher names = NAME.matcher(text);
		while (names.find() && names.start() < NAME_BEFORE) {
			PlayerInfo found = online.get(names.group());
			if (found != null) return found;
		}
		return null;
	}

	private static boolean mentionsMe(Component message, String text, PlayerInfo sender) {
		Minecraft client = Minecraft.getInstance();
		if (message.getContents() instanceof TranslatableContents whisper && whisper.getKey().equals(WHISPER)) return true;
		if (client.player == null || sender == null || sender.getProfile().id().equals(client.player.getUUID())) return false;
		String own = client.player.getScoreboardName();
		int said = text.indexOf(sender.getProfile().name()) + sender.getProfile().name().length();
		return Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(own) + "(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE).matcher(text).find(said);
	}

	/** Copies the message at a place on the screen. @return whether there was one */
	public boolean copy(double x, double y) {
		Minecraft client = Minecraft.getInstance();
		if (!copy.on() || !((Object) client.gui.hud.getChat() instanceof ChatLines lines)) return false;
		GuiMessage message = lines.sanadianhud$at(x, y, client.getWindow().getGuiScaledHeight());
		if (message == null) return false;
		client.keyboardHandler.setClipboard(originals.getOrDefault(message.content(), message.content().getString()));
		copiedAt = Util.getMillis();
		copiedX = x;
		copiedY = y;
		return true;
	}

	/** A short note where the message was copied. */
	public void drawCopied(GuiGraphicsExtractor graphics) {
		float left = 1 - (Util.getMillis() - copiedAt) / (float) COPIED_MILLIS;
		if (left <= 0) return;
		Canvas canvas = new Canvas(graphics).seen(Math.min(1, 6 * left));
		canvas.push((float) copiedX + 6, (float) copiedY - 16, 1);
		canvas.panel(0, 0, canvas.width(Canvas.Type.SMALL, COPIED) + 10, 14);
		canvas.text(Canvas.Type.SMALL, COPIED, 5, 7, 0xFFFFFFFF);
		canvas.pop();
	}

	public int memory() {
		return memory.on() ? LONG_MEMORY : VANILLA_MEMORY;
	}

	/** The messages moved up by this many lines, or down when it is negative. */
	public void moved(int lines, int most) {
		if (!slide.on() || lines == 0) return;
		offset.push(lines);
		if (Math.abs(offset.value()) > most) offset.jump(Math.copySign(most, offset.value()));
	}

	/** How many lines below their place the messages still are. Call once per frame. */
	public float slide() {
		return slide.on() ? offset.to(0) : 0;
	}
}
