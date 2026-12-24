package grindbrain.claude;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Talks to the Claude API. Plain HTTP, because the official library would bring its own web and JSON libraries into the game. */
public final class Claude {
	private static final String VERSION = "2026-10-21";
	private static final Duration PATIENCE = Duration.ofMinutes(4);
	private static final int TRIES = 3;
	private static final int LONGEST_WAIT = 20;

	/** @param efforts how hard it can be told to think, or nothing if that can't be set */
	public record Model(String id, String name, String created, Set<String> efforts) {}

	/** Something went wrong, in words for the player. */
	public static final class Problem extends RuntimeException {
		/** The answer's status, or 0 if there was no answer. */
		public final int status;

		Problem(int status, String message) {
			super(message);
			this.status = status;
		}
	}

	private final Supplier<String> address;
	private final KeyFile key;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
	private List<Model> models;

	/** @param address without a slash at the end */
	public Claude(Supplier<String> address, KeyFile key) {
		this.address = address;
		this.key = key;
	}

	public KeyFile key() {
		return key;
	}

	/** Forgets what the last key could use. */
	public void forgetModels() {
		models = null;
	}

	/** The models if they were asked for before, else null. */
	public List<Model> knownModels() {
		return models;
	}

	/** What this key can use, the newest first. */
	public CompletableFuture<List<Model>> models() {
		if (models != null) return CompletableFuture.completedFuture(models);
		return send(request("/v1/models?limit=1000").GET().build(), 1, () -> true).thenApply(json -> {
			List<Model> found = new ArrayList<>();
			for (JsonElement element : json.getAsJsonArray("data")) {
				JsonObject model = element.getAsJsonObject();
				String id = model.get("id").getAsString();
				found.add(new Model(id, text(model, "display_name", id), text(model, "created_at", ""), efforts(model)));
			}
			found.sort(Comparator.comparing(Model::created).reversed());
			if (found.isEmpty()) throw new Problem(0, "Your key can't use any model.");
			models = List.copyOf(found);
			return models;
		});
	}

	private static String text(JsonObject json, String name, String otherwise) {
		return json.has(name) && json.get(name).isJsonPrimitive() ? json.get(name).getAsString() : otherwise;
	}

	private static Set<String> efforts(JsonObject model) {
		Set<String> efforts = new HashSet<>();
		if (model.get("capabilities") instanceof JsonObject all && all.get("effort") instanceof JsonObject effort) {
			for (String level : List.of("low", "medium", "high")) if (effort.get(level) instanceof JsonObject one && one.has("supported") && one.get("supported").getAsBoolean()) efforts.add(level);
		}
		return efforts;
	}

	/** The model the player chose if their key can use it, else the newest Opus, else the newest. */
	public static Model pick(List<Model> models, String chosen) {
		return models.stream().filter(model -> model.id().equals(chosen)).findFirst()
				.or(() -> models.stream().filter(model -> model.id().contains("opus")).findFirst())
				.orElseGet(models::getFirst);
	}

	/**
	 * @param betas features to switch on, or empty
	 * @param wanted whether to try again if it did not work. Called on another thread
	 */
	CompletableFuture<JsonObject> message(JsonObject body, String betas, BooleanSupplier wanted) {
		HttpRequest.Builder request = request("/v1/messages").header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body.toString()));
		if (!betas.isEmpty()) request.header("anthropic-beta", betas);
		return send(request.build(), 1, wanted);
	}

	private HttpRequest.Builder request(String path) {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(address.get() + path)).timeout(PATIENCE).header("x-api-key", key.key()).header("anthropic-version", VERSION);
		if (!key.workspace().isEmpty()) request.header("anthropic-workspace-id", key.workspace());
		return request;
	}

	private CompletableFuture<JsonObject> send(HttpRequest request, int attempt, BooleanSupplier wanted) {
		return http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).handle((response, error) -> {
			if (error == null && response.statusCode() == 200) return CompletableFuture.completedFuture(read(response.body()));
			boolean again = error != null ? cause(error) instanceof IOException : response.statusCode() == 429 || response.statusCode() >= 500;
			if (!again || attempt >= TRIES) return CompletableFuture.<JsonObject>failedFuture(error != null ? noAnswer(cause(error)) : problem(response));
			long wait = error == null ? response.headers().firstValue("retry-after").map(Claude::seconds).orElse(2L * attempt) : 2L * attempt;
			if (wait > LONGEST_WAIT) return CompletableFuture.<JsonObject>failedFuture(problem(response));
			Executor later = CompletableFuture.delayedExecutor(wait, TimeUnit.SECONDS);
			return CompletableFuture.supplyAsync(wanted::getAsBoolean, later).thenCompose(still -> still ? send(request, attempt + 1, wanted) : CompletableFuture.failedFuture(new CancellationException()));
		}).thenCompose(result -> result);
	}

	private static long seconds(String header) {
		try {
			return Math.max(0, (long) Math.ceil(Double.parseDouble(header)));
		} catch (NumberFormatException e) {
			return LONGEST_WAIT + 1;
		}
	}

	private static Throwable cause(Throwable error) {
		return error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
	}

	private static JsonObject read(String body) {
		try {
			return JsonParser.parseString(body).getAsJsonObject();
		} catch (JsonParseException | IllegalStateException e) {
			throw new Problem(0, "That was no answer from Claude. Is something between you and the internet, such as a login page?");
		}
	}

	private static Problem noAnswer(Throwable error) {
		return new Problem(0, error instanceof java.net.http.HttpTimeoutException ? "Claude took too long to answer. Try again." : "I can't reach Claude. Check your connection.");
	}

	private static Problem problem(HttpResponse<String> response) {
		String said = "";
		try {
			if (JsonParser.parseString(response.body()).getAsJsonObject().get("error") instanceof JsonObject error) said = text(error, "message", "");
		} catch (JsonParseException | IllegalStateException e) {
			// The status says enough.
		}
		String reason = said.isEmpty() ? "" : " Claude says: " + said;
		return new Problem(response.statusCode(), switch (response.statusCode()) {
			case 401 -> "Your key is wrong or no longer valid. Put in another one on the settings page.";
			case 402 -> "There is no credit left for your key. Add some at console.anthropic.com.";
			case 403 -> "Your key is not allowed to do that." + reason;
			case 404 -> "Your key can't use this model. Pick another one on the settings page.";
			case 413 -> "This talk got too long. Start a new one.";
			case 429 -> "Your key has asked too much for now. Try again in " + minutes(response.headers().firstValue("retry-after").map(Claude::seconds).orElse(60L)) + "." + reason;
			case 400 -> "Claude did not take the question." + reason;
			default -> response.statusCode() >= 500 ? "Claude is too busy right now. Try again in a minute." : "Claude answered with error " + response.statusCode() + "." + reason;
		});
	}

	private static String minutes(long seconds) {
		long minutes = Math.max(1, Math.ceilDiv(seconds, 60));
		return minutes == 1 ? "a minute" : minutes + " minutes";
	}

	/** Names and values in turn. */
	public static JsonObject object(Object... namesAndValues) {
		JsonObject json = new JsonObject();
		for (int i = 0; i < namesAndValues.length; i += 2) {
			String name = (String) namesAndValues[i];
			switch (namesAndValues[i + 1]) {
				case JsonElement value -> json.add(name, value);
				case Number value -> json.addProperty(name, value);
				case Boolean value -> json.addProperty(name, value);
				case Object value -> json.addProperty(name, value.toString());
			}
		}
		return json;
	}
}
