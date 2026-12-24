package kittracker.gui;

import kittracker.Kit;
import kittracker.KitCode;
import kittracker.Schematics;
import kittracker.Settings;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Gets kits in and out: as a code for a friend, or from the schematic that is being built. */
final class ShareScreen extends TrackerScreen {
	private static final int ROW_HEIGHT = 44;
	private static final int TOP = 34;

	private String status = "";
	private boolean failed;

	ShareScreen() {
		super("Share");
	}

	@Override
	protected void init() {
		super.init();
		Settings settings = tracker.settings();
		boolean empty = tracker.kit().lines.isEmpty();
		button(left, TOP, panelWidth, "Copy \"" + tracker.kit().name + "\" as a code", null, () -> {
			String code = KitCode.write(tracker.kit(), tracker.registries());
			minecraft.keyboardHandler.setClipboard(code);
			say("Copied " + code.length() + " characters. Paste them to a friend.", false);
		}).active = !empty;
		button(left, TOP + ROW_HEIGHT, panelWidth, "Add the kit you copied", null, () -> {
			Kit kit = KitCode.read(minecraft.keyboardHandler.getClipboard(), tracker.registries());
			if (kit == null || kit.lines.isEmpty()) {
				say("There is no kit code in what you copied.", true);
				return;
			}
			settings.kits.add(kit);
			settings.current = settings.kits.size() - 1;
			tracker.changed();
			minecraft.gui.setScreen(new KitScreen());
		});
		button(left, TOP + 2 * ROW_HEIGHT, panelWidth, "Add the schematic you are building", null, () -> {
			String problem = tracker.schematics().makeKit();
			if (problem == null) minecraft.gui.setScreen(new KitScreen());
			else say(problem, true);
		}).active = Schematics.available();
		footer(button(0, 0, 0, "Back", null, () -> minecraft.gui.setScreen(new KitScreen())));
	}

	private void say(String text, boolean problem) {
		status = text;
		failed = problem;
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		help(graphics, 0, "A line of text with everything in this kit. Works in Discord and in any chat.");
		help(graphics, 1, "Copy a friend's code first. It becomes a kit of its own.");
		help(graphics, 2, Schematics.available() ? "Everything Litematica's selected placement still needs. Click it again later to leave out what you have built." : "Needs the mod Litematica.");
		graphics.centeredText(font, status, width / 2, height - 40, failed ? RED : GREEN);
	}

	private void help(GuiGraphicsExtractor graphics, int row, String text) {
		graphics.textWithWordWrap(font, Component.literal(text), left + 2, TOP + row * ROW_HEIGHT + 21, panelWidth - 4, GREY);
	}
}
