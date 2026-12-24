package grindbrain.gui;

import com.mojang.blaze3d.platform.InputConstants;
import grindbrain.Brain;
import grindbrain.Brain.Entry;
import grindbrain.Brain.Who;
import grindbrain.Config;
import grindbrain.claude.Claude;
import grindbrain.claude.Claude.Model;
import grindbrain.claude.KeyFile;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** The talk with everything said so far, and the page with the key. */
public final class BrainScreen extends Screen {
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GREY = 0xFFA8A8B0;
	private static final int BLUE = 0xFF7FB2FF;
	private static final int PURPLE = 0xFFC9A6FF;
	private static final int GREEN = 0xFF62E08A;
	private static final int RED = 0xFFFF8A8A;
	private static final int YELLOW = 0xFFFFD35A;
	private static final int PANEL = 0xEC101116;
	private static final int ACCENT = 0xFF3C7BFF;
	private static final int LINE = 10;
	private static final int GAP = 3;
	private static final int OPTION_HEIGHT = 16;
	private static final int LONGEST = 500;
	private static final int DOT_MILLIS = 400;
	private static final List<String> EXAMPLES = List.of("what should I do next?", "what do I still need for 5 kits?", "where are my totems?", "dig 100 blocks, come back and put everything away", "chop 10 trees", "save this place as base");
	private static final List<String> EFFORTS = List.of("low", "medium", "high");
	/** What was typed before, for the arrow keys. */
	private static final List<String> TYPED = new ArrayList<>();

	private record Line(FormattedCharSequence text, int color) {}

	private record Zone(int x, int y, int width, int height, Consumer<MouseButtonEvent> action) {
		boolean contains(double mouseX, double mouseY) {
			return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
		}
	}

	private final Brain brain;
	private final Config config;
	private final List<Zone> zones = new ArrayList<>();
	private int left;
	private int top;
	private int panelWidth;
	private int panelHeight;
	private boolean settings;
	private EditBox input;
	private EditBox keyBox;
	private Button start;
	private Button no;
	private Button send;
	private int recalled = TYPED.size();
	/** Lines scrolled up from the newest. */
	private double scroll;
	private String note = "";
	private boolean asksModels;

	public BrainScreen(Brain brain) {
		super(Component.literal("Grind Brain"));
		this.brain = brain;
		config = brain.config();
	}

	@Override
	protected void init() {
		panelWidth = Math.min(width - 12, 400);
		panelHeight = Math.min(height - 12, 250);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		int right = left + panelWidth - 6;
		if (settings) {
			initSettings(right);
			return;
		}
		button(right - 56, top + 5, 56, "Settings", () -> open(true));
		button(right - 116, top + 5, 56, "New talk", brain::clear);
		int bottom = top + panelHeight - 22;
		String before = input == null ? "" : input.getValue();
		input = addRenderableWidget(new EditBox(font, left + 6, bottom, panelWidth - 68, 16, Component.literal("Order")));
		input.setMaxLength(LONGEST);
		input.setHint(Component.literal("Say what you want, or ask something"));
		input.setValue(before);
		send = button(right - 52, bottom - 1, 52, "Send", this::send);
		start = button(right - 116, bottom - 22, 56, "Yes", () -> answer(true));
		no = button(right - 56, bottom - 22, 56, "No", () -> answer(false));
		setInitialFocus(input);
	}

	private void initSettings(int right) {
		button(right - 56, top + 5, 56, "Back", () -> open(false));
		int y = top + 118;
		keyBox = addRenderableWidget(new EditBox(font, left + 8, y, panelWidth - 128, 16, Component.literal("Key")));
		keyBox.setMaxLength(300);
		keyBox.setHint(Component.literal(brain.claude().key().isSet() ? "a key is saved" : "paste your Claude API key"));
		// Nobody should read it over a shoulder or in a stream.
		keyBox.addFormatter((text, from) -> FormattedCharSequence.forward("*".repeat(text.length()), net.minecraft.network.chat.Style.EMPTY));
		button(right - 112, y - 1, 52, "Save", this::saveKey);
		button(right - 56, y - 1, 56, "Remove", this::removeKey).active = brain.claude().key().isSet();
		if (brain.canAskClaude()) askModels();
	}

	private Button button(int x, int y, int buttonWidth, String text, Runnable action) {
		return addRenderableWidget(Button.builder(Component.literal(text), pressed -> action.run()).bounds(x, y, buttonWidth, 18).build());
	}

	private void open(boolean page) {
		settings = page;
		note = "";
		rebuildWidgets();
	}

	// Talking

	private void send() {
		String text = input.getValue().strip();
		if (text.isEmpty()) return;
		TYPED.remove(text);
		TYPED.add(text);
		recalled = TYPED.size();
		input.setValue("");
		scroll = 0;
		brain.hear(text);
	}

	private void answer(boolean yes) {
		scroll = 0;
		brain.talk().answer(yes);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (!settings && getFocused() == input) {
			if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
				send();
				return true;
			}
			if (event.key() == InputConstants.KEY_UP || event.key() == InputConstants.KEY_DOWN) {
				recalled = Math.clamp(recalled + (event.key() == InputConstants.KEY_UP ? -1 : 1), 0, TYPED.size());
				input.setValue(recalled < TYPED.size() ? TYPED.get(recalled) : "");
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		for (Zone zone : zones) {
			if (!zone.contains(event.x(), event.y())) continue;
			zone.action().accept(event);
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
		scroll += vertical * 3;
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean isInGameUi() {
		return true;
	}

	// Settings

	private void saveKey() {
		String key = keyBox.getValue().strip();
		if (!KeyFile.isKey(key)) {
			note = "That is no key. It is one long word without spaces.";
			return;
		}
		change(key);
		keyBox.setValue("");
		if (brain.claude().key().isSet()) note = "Saved on this computer only.";
		rebuildWidgets();
	}

	private void removeKey() {
		change("");
		if (!brain.claude().key().isSet()) note = "The key is gone from this computer.";
		rebuildWidgets();
	}

	private void change(String key) {
		note = "";
		try {
			brain.claude().key().set(key);
		} catch (IOException e) {
			note = "The file with the key could not be changed: " + e.getMessage();
		}
		brain.claude().forgetModels();
		brain.talk().reset();
	}

	private void askModels() {
		if (brain.claude().knownModels() != null || asksModels) return;
		asksModels = true;
		brain.claude().models().whenCompleteAsync((models, error) -> {
			asksModels = false;
			if (error != null) note = (error instanceof CompletionException && error.getCause() != null ? error.getCause() : error).getMessage();
		}, minecraft);
	}

	private void nextModel(int step) {
		List<Model> models = brain.claude().knownModels();
		if (models == null) return;
		int now = models.indexOf(Claude.pick(models, config.model));
		config.model = models.get(Math.floorMod(now + step, models.size())).id();
		config.save();
	}

	private String modelName() {
		List<Model> models = brain.claude().knownModels();
		if (models != null) return Claude.pick(models, config.model).name();
		return !brain.canAskClaude() ? "add a key first" : asksModels ? "asking ..." : "unknown";
	}

	// Drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		zones.clear();
		graphics.fill(left, top, left + panelWidth, top + panelHeight, PANEL);
		graphics.fill(left, top, left + panelWidth, top + 1, ACCENT);
		graphics.text(font, settings ? "Settings" : "Grind Brain", left + 8, top + 10, WHITE);
		if (settings) {
			drawSettings(graphics, mouseX, mouseY);
		} else {
			boolean asked = brain.talk().question() != null;
			start.visible = asked;
			no.visible = asked;
			send.setMessage(Component.literal("Send"));
			long used = brain.talk().used();
			if (used > 0) graphics.text(font, String.format(Locale.ROOT, "%,d tokens used", used), left + 8 + font.width("Grind Brain") + 10, top + 10, GREY);
			drawTalk(graphics, mouseX, mouseY, asked);
		}
		super.extractRenderState(graphics, mouseX, mouseY, delta);
	}

	private void drawTalk(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean asked) {
		int listTop = top + 28;
		int listBottom = top + panelHeight - (asked ? 48 : 28);
		if (brain.entries().isEmpty()) {
			drawExamples(graphics, listTop, mouseX, mouseY);
			return;
		}
		List<Line> lines = new ArrayList<>();
		for (Entry entry : brain.entries()) lines.addAll(lines(entry));
		if (brain.talk().isBusy()) lines.add(new Line(Component.literal("Claude is thinking" + ".".repeat((int) (System.currentTimeMillis() / DOT_MILLIS % 4))).getVisualOrderText(), PURPLE));
		int fit = (listBottom - listTop) / LINE;
		scroll = Math.clamp(scroll, 0, Math.max(0, lines.size() - fit));
		int first = Math.max(0, lines.size() - fit - (int) scroll);
		for (int i = 0; i < Math.min(fit, lines.size()); i++) {
			Line line = lines.get(first + i);
			if (line.text() != null) graphics.text(font, line.text(), left + 8, listTop + i * LINE, line.color());
		}
		if (lines.size() > fit) {
			int track = listBottom - listTop;
			int bar = Math.max(10, track * fit / lines.size());
			int at = listTop + (track - bar) * first / (lines.size() - fit);
			graphics.fill(left + panelWidth - 4, at, left + panelWidth - 2, at + bar, 0x80FFFFFF);
		}
	}

	private List<Line> lines(Entry entry) {
		int color = switch (entry.who()) {
			case YOU -> BLUE;
			case BRAIN -> WHITE;
			case CLAUDE -> PURPLE;
			case PROBLEM -> RED;
		};
		List<Line> lines = new ArrayList<>();
		String text = entry.who() == Who.YOU ? "> " + entry.text() : entry.text();
		for (String part : text.split("\n")) {
			if (part.isBlank()) lines.add(new Line(null, 0));
			else font.split(Component.literal(part), panelWidth - 20).forEach(line -> lines.add(new Line(line, color)));
		}
		if (entry.who() != Who.YOU) lines.add(new Line(null, 0));
		return lines;
	}

	private void drawExamples(GuiGraphicsExtractor graphics, int y, int mouseX, int mouseY) {
		graphics.text(font, "Type it in your own words. Click one to try it:", left + 8, y, GREY);
		y += LINE + GAP * 2;
		for (String example : EXAMPLES) {
			boolean hovered = mouseX >= left + 8 && mouseX < left + panelWidth - 8 && mouseY >= y && mouseY < y + 14;
			graphics.fill(left + 8, y, left + panelWidth - 8, y + 14, hovered ? 0x40FFFFFF : 0x20FFFFFF);
			graphics.text(font, example, left + 13, y + 3, WHITE);
			zones.add(new Zone(left + 8, y, panelWidth - 16, 14, click -> {
				input.setValue(example);
				setFocused(input);
			}));
			y += 14 + GAP;
		}
	}

	private void drawSettings(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int y = top + 28;
		String about = "Orders and questions about your kits, chests and waypoints work without any of this. For everything else you can add your own Claude API key from console.anthropic.com. "
				+ "Every question then costs a little on that account. Claude gets what you type, where you stand, and what it looks up: your kit, chests, waypoints and bag. It never gets your name or the server's.";
		for (FormattedCharSequence line : Stream.of(about).flatMap(text -> font.split(Component.literal(text), panelWidth - 16).stream()).toList()) {
			graphics.text(font, line, left + 8, y, GREY);
			y += LINE;
		}
		y = top + 142;
		option(graphics, y, "Ask Claude what I don't understand", config.askClaude ? "on" : "off", config.askClaude ? GREEN : RED, mouseX, mouseY, step -> {
			config.askClaude ^= true;
			config.save();
		});
		option(graphics, y + OPTION_HEIGHT, "Model", modelName(), YELLOW, mouseX, mouseY, this::nextModel);
		option(graphics, y + OPTION_HEIGHT * 2, "How long it thinks", config.effort, YELLOW, mouseX, mouseY, step -> {
			config.effort = EFFORTS.get(Math.floorMod(EFFORTS.indexOf(config.effort) + step, EFFORTS.size()));
			config.save();
		});
		int noteY = y + OPTION_HEIGHT * 3 + GAP;
		for (FormattedCharSequence line : font.split(Component.literal(note), panelWidth - 16)) {
			if (noteY > top + panelHeight - LINE) break;
			graphics.text(font, line, left + 8, noteY, YELLOW);
			noteY += LINE;
		}
	}

	private void option(GuiGraphicsExtractor graphics, int y, String name, String value, int color, int mouseX, int mouseY, Consumer<Integer> change) {
		boolean hovered = mouseX >= left + 8 && mouseX < left + panelWidth - 8 && mouseY >= y && mouseY < y + OPTION_HEIGHT - 2;
		graphics.fill(left + 8, y, left + panelWidth - 8, y + OPTION_HEIGHT - 2, hovered ? 0x40FFFFFF : 0x20FFFFFF);
		graphics.text(font, name, left + 13, y + 3, WHITE);
		graphics.text(font, value, left + panelWidth - 13 - font.width(value), y + 3, color);
		zones.add(new Zone(left + 8, y, panelWidth - 16, OPTION_HEIGHT - 2, click -> change.accept(click.hasShiftDown() ? -1 : 1)));
	}
}
