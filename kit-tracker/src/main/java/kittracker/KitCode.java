package kittracker;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import net.minecraft.core.HolderLookup;

/** Turns a kit into a line of text to send to a friend, and back. */
public final class KitCode {
	private static final String START = "KIT1-";
	private static final Pattern CODE = Pattern.compile(START + "([A-Za-z0-9_-]+)");
	/** Far more than any kit needs, so a bad code cannot fill the memory. */
	private static final int MAX_BYTES = 1 << 20;
	private static final int MAX_NAME = 40;
	private static final int MAX_WANTED = 9999;
	private static final int MAX_COUNT = 1_000_000;

	private KitCode() {}

	public static String write(Kit kit, HolderLookup.Provider registries) {
		ByteArrayOutputStream packed = new ByteArrayOutputStream();
		try (DeflaterOutputStream out = new DeflaterOutputStream(packed, new Deflater(Deflater.BEST_COMPRESSION))) {
			out.write(kit.save(registries).toString().getBytes(StandardCharsets.UTF_8));
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		return START + Base64.getUrlEncoder().withoutPadding().encodeToString(packed.toByteArray());
	}

	/** Finds the code anywhere in the text. Null when there is none, or it is damaged. */
	public static Kit read(String text, HolderLookup.Provider registries) {
		Matcher matcher = CODE.matcher(text);
		if (!matcher.find()) return null;
		try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(Base64.getUrlDecoder().decode(matcher.group(1))))) {
			byte[] json = in.readNBytes(MAX_BYTES);
			Kit kit = Kit.load(JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject(), registries);
			kit.name = kit.name.substring(0, Math.min(kit.name.length(), MAX_NAME));
			kit.wanted = Math.clamp(kit.wanted, 1, MAX_WANTED);
			kit.lines.removeIf(line -> line.count <= 0);
			for (Kit.Line line : kit.lines) line.count = Math.min(line.count, MAX_COUNT);
			return kit;
		} catch (IOException | JsonParseException | IllegalStateException | IllegalArgumentException | NullPointerException | UnsupportedOperationException e) {
			KitTracker.LOGGER.info("Not a kit code: {}", e.toString());
			return null;
		}
	}
}
