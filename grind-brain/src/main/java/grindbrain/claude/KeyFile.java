package grindbrain.claude;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.List;
import java.util.Set;

/** The player's own API key, in a file that only their account can read where the system knows such a thing. It is never written anywhere else. */
public final class KeyFile {
	private final Path file;
	private String key = "";
	private String workspace = "";

	public KeyFile(Path file) {
		this.file = file;
		if (!Files.exists(file)) return;
		try {
			List<String> lines = Files.readAllLines(file).stream().map(String::strip).filter(line -> !line.isEmpty()).toList();
			if (!lines.isEmpty() && isKey(lines.getFirst())) key = lines.getFirst();
			if (lines.size() > 1 && isKey(lines.get(1))) workspace = lines.get(1);
		} catch (IOException e) {
			// Then there is no key, and the settings page says so.
		}
	}

	/** Whether it could be sent at all. Whether it is right only the server knows. */
	public static boolean isKey(String text) {
		return text.length() >= 8 && text.chars().allMatch(c -> c > ' ' && c < 127);
	}

	public boolean isSet() {
		return !key.isEmpty();
	}

	String key() {
		return key;
	}

	/** Only keys for a whole organization need one. It stands on the second line of the file. */
	String workspace() {
		return workspace;
	}

	/** @param text the key, or empty to forget it */
	public void set(String text) throws IOException {
		Files.deleteIfExists(file);
		key = "";
		workspace = "";
		if (text.isEmpty()) return;
		Files.createDirectories(file.getParent());
		Files.createFile(file);
		// Before the key is in it.
		if (Files.getFileStore(file).supportsFileAttributeView("posix")) Files.setPosixFilePermissions(file, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
		Files.writeString(file, text);
		key = text;
	}
}
