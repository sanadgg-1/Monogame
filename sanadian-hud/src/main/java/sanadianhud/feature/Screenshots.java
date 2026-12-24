package sanadianhud.feature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import sanadianhud.SanadianHud;

/** Buttons behind the message about a new screenshot: copy it, open its folder, or delete it. */
public final class Screenshots extends Feature {
	private static final String SAVED = "screenshot.success";
	private static final String COPY = "copy";
	private static final String DELETE = "delete";
	private static final int COPY_SECONDS = 20;
	/** The programs get the file in here, so its name is never a part of a command. */
	private static final String FILE = "SANADIANHUD_FILE";
	private static final List<String> WINDOWS = List.of("powershell", "-NoProfile", "-NonInteractive", "-STA", "-Command", """
			$ErrorActionPreference = 'Stop'
			Add-Type -AssemblyName System.Windows.Forms, System.Drawing
			$data = New-Object Windows.Forms.DataObject
			$data.SetImage([Drawing.Image]::FromFile($env:SANADIANHUD_FILE))
			$files = New-Object Collections.Specialized.StringCollection
			[void]$files.Add($env:SANADIANHUD_FILE)
			$data.SetFileDropList($files)
			[Windows.Forms.Clipboard]::SetDataObject($data, $true)""");
	private static final List<String> MAC = List.of("osascript", "-e", "set the clipboard to (read (POSIX file (system attribute \"" + FILE + "\")) as «class PNGf»)");
	private static final List<String> WAYLAND = List.of("sh", "-c", "wl-copy --type image/png < \"$" + FILE + "\"");
	private static final List<String> X11 = List.of("sh", "-c", "xclip -selection clipboard -t image/png -i \"$" + FILE + "\"");

	/** Screenshots of this session by a name that no server can guess. */
	private final Map<String, Path> taken = new HashMap<>();
	/** The one that gets deleted at the next click. */
	private String asked;

	Screenshots() {
		super("screenshots", "Screenshot buttons", "Copy, open the folder or delete, right behind the message in chat", true);
	}

	@Override
	void register() {}

	/** Adds the buttons to the message about a saved screenshot. */
	public Component withButtons(Component message) {
		if (!on || !(message.getContents() instanceof TranslatableContents saved) || !saved.getKey().equals(SAVED) || saved.getArgs().length != 1) return message;
		if (!(saved.getArgs()[0] instanceof Component name) || !(name.getStyle().getClickEvent() instanceof ClickEvent.OpenFile open)) return message;
		Path file = Path.of(open.path());
		// A panorama is a folder.
		if (!Files.isRegularFile(file)) return message;
		String id = UUID.randomUUID().toString();
		taken.put(id, file);
		return Component.empty().append(message).append(" ")
				.append(button("Copy", "Copy the picture, to paste it somewhere else", action(COPY, id))).append(" ")
				.append(button("Folder", "Open the folder with your screenshots", new ClickEvent.OpenFile(file.getParent()))).append(" ")
				.append(button("Delete", "Delete this screenshot", action(DELETE, id)));
	}

	private static ClickEvent action(String action, String id) {
		return new ClickEvent.Custom(Identifier.fromNamespaceAndPath("sanadianhud", action + "/" + id), Optional.empty());
	}

	private static MutableComponent button(String name, String about, ClickEvent click) {
		return Component.literal("[" + name + "]").withStyle(style -> style.withColor(SanadianHud.style().accent(0.5F) & 0xFFFFFF).withClickEvent(click).withHoverEvent(new HoverEvent.ShowText(Component.literal(about))));
	}

	/** @return whether the click was on one of the buttons */
	public boolean click(ClickEvent event) {
		if (!(event instanceof ClickEvent.Custom custom) || !custom.id().getNamespace().equals("sanadianhud")) return false;
		String[] action = custom.id().getPath().split("/");
		Path file = action.length == 2 ? taken.get(action[1]) : null;
		if (file == null) return true;
		if (!Files.exists(file)) {
			say("That screenshot is gone already.", ChatFormatting.GRAY);
		} else if (action[0].equals(COPY)) {
			Util.ioPool().execute(() -> {
				boolean copied = copy(file);
				client.execute(() -> say(copied ? "Copied, ready to paste." : "Your system did not let me copy it. Click the file name to open it instead.", copied ? ChatFormatting.GREEN : ChatFormatting.RED));
			});
		} else if (action[0].equals(DELETE) && !action[1].equals(asked)) {
			asked = action[1];
			say("Click Delete once more and " + file.getFileName() + " is gone for good.", ChatFormatting.YELLOW);
		} else if (action[0].equals(DELETE)) {
			try {
				Files.delete(file);
				say("Deleted " + file.getFileName() + ".", ChatFormatting.GRAY);
			} catch (IOException e) {
				SanadianHud.LOGGER.warn("Could not delete {}", file, e);
				say("Could not delete it.", ChatFormatting.RED);
			}
		}
		return true;
	}

	private void say(String text, ChatFormatting color) {
		client.gui.hud.getChat().addClientSystemMessage(Component.literal(text).withStyle(color));
	}

	private static boolean copy(Path file) {
		return switch (Util.getPlatform()) {
			case WINDOWS -> run(WINDOWS, file);
			case OSX -> run(MAC, file);
			default -> System.getenv("WAYLAND_DISPLAY") != null && run(WAYLAND, file) || run(X11, file);
		};
	}

	private static boolean run(List<String> command, Path file) {
		try {
			ProcessBuilder program = new ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
			program.environment().put(FILE, file.toAbsolutePath().toString());
			Process process = program.start();
			if (process.waitFor(COPY_SECONDS, TimeUnit.SECONDS)) return process.exitValue() == 0;
			process.destroy();
		} catch (IOException e) {
			SanadianHud.LOGGER.warn("Could not copy {}: {}", file, e.getMessage());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		return false;
	}
}
