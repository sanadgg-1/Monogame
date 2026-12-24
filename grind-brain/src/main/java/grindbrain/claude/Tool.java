package grindbrain.claude;

import com.google.gson.JsonObject;
import java.util.function.Function;

/**
 * Something Claude can look up or do.
 *
 * @param schema what it takes, as a JSON schema
 * @param ask what the player reads before it is done, or null if it needs no yes
 * @param run does it on the game's thread and tells Claude how it went. It throws {@link IllegalArgumentException} if the input makes no sense
 */
public record Tool(String name, String description, JsonObject schema, Function<JsonObject, String> ask, Function<JsonObject, String> run) {}
