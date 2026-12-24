package grindbrain.test;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import grindbrain.Brain;
import grindworker.GrindWorker;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.StreamSupport;
import kittracker.Kit;
import kittracker.KitTracker;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Talks to a server that answers like the Claude API, and checks what is sent there. */
@SuppressWarnings("UnstableApiUsage")
public final class ClaudeClientTest extends BrainTest {
	private static final String KEY = "test-key-that-opens-nothing";
	private static final String NEWEST = "test-opus-2";

	/** @param after what a waiting client is told */
	private record Reply(int status, String body, String after) {}

	private record Call(String path, String key, String version, String betas, JsonObject body) {}

	private final Queue<Reply> replies = new ConcurrentLinkedQueue<>();
	private final List<Call> calls = new CopyOnWriteArrayList<>();
	private HttpServer api;

	@Override
	protected void run() {
		try {
			api = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		api.createContext("/", this::serve);
		api.start();
		System.setProperty("grindbrain.api", "http://127.0.0.1:" + api.getAddress().getPort());
		try {
			joined(() -> {
				context.runOnClient(client -> {
					Kit kit = KitTracker.tracker().kit();
					kit.wanted = 2;
					kit.add(new ItemStack(Items.TOTEM_OF_UNDYING), 2);
					KitTracker.tracker().changed();
				});
				key();
				question();
				tools();
				jobs();
				troubles();
				remove();
			});
		} finally {
			System.clearProperty("grindbrain.api");
			api.stop(0);
		}
	}

	// The server

	private void serve(HttpExchange exchange) throws IOException {
		String text = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		var headers = exchange.getRequestHeaders();
		String path = exchange.getRequestURI().getPath();
		calls.add(new Call(path, headers.getFirst("x-api-key"), headers.getFirst("anthropic-version"), headers.getFirst("anthropic-beta"), text.isEmpty() ? null : JsonParser.parseString(text).getAsJsonObject()));
		Reply reply = path.equals("/v1/models") ? new Reply(200, """
				{"data": [
					{"type": "model", "id": "test-opus-1", "display_name": "Test Opus 1", "created_at": "2025-01-01T00:00:00Z", "capabilities": {"effort": {"supported": true, "low": {"supported": true}, "medium": {"supported": true}, "high": {"supported": true}}}},
					{"type": "model", "id": "test-small-3", "display_name": "Test Small 3", "created_at": "2026-12-01T00:00:00Z", "capabilities": {"effort": {"supported": false, "low": {"supported": false}}}},
					{"type": "model", "id": "test-opus-2", "display_name": "Test Opus 2", "created_at": "2026-10-01T00:00:00Z", "capabilities": {"effort": {"supported": true, "low": {"supported": true}, "medium": {"supported": true}, "high": {"supported": true}}}}
				], "has_more": false}""", null) : replies.poll();
		if (reply == null) reply = new Reply(500, "{\"type\": \"error\", \"error\": {\"type\": \"api_error\", \"message\": \"the test has no answer\"}}", null);
		byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().add("Content-Type", "application/json");
		if (reply.after() != null) exchange.getResponseHeaders().add("retry-after", reply.after());
		exchange.sendResponseHeaders(reply.status(), bytes.length);
		exchange.getResponseBody().write(bytes);
		exchange.close();
	}

	private void reply(String stop, String content) {
		replies.add(new Reply(200, "{\"id\": \"msg\", \"type\": \"message\", \"role\": \"assistant\", \"model\": \"" + NEWEST + "\", \"content\": [" + content + "], \"stop_reason\": \"" + stop
				+ "\", \"usage\": {\"input_tokens\": 100, \"cache_read_input_tokens\": null, \"output_tokens\": 20}}", null));
	}

	private void error(int status, String type, String after) {
		replies.add(new Reply(status, "{\"type\": \"error\", \"error\": {\"type\": \"" + type + "\", \"message\": \"" + type + " from the test\"}}", after));
	}

	private static String text(String text) {
		return "{\"type\": \"text\", \"text\": \"" + text + "\"}";
	}

	private static String use(String id, String tool, String input) {
		return "{\"type\": \"tool_use\", \"id\": \"" + id + "\", \"name\": \"" + tool + "\", \"input\": " + input + "}";
	}

	private JsonObject sent() {
		return calls.getLast().body();
	}

	private static List<JsonObject> objects(JsonElement array) {
		return StreamSupport.stream(array.getAsJsonArray().spliterator(), false).map(JsonElement::getAsJsonObject).toList();
	}

	private List<JsonObject> messages() {
		return objects(sent().get("messages"));
	}

	private void ask(String text) {
		if (!screenName().equals("BrainScreen")) openScreen("key.grindbrain.open");
		say(text);
		settle();
		System.out.println("RESULT timing " + text + " -> " + last().replace("\n", " | "));
	}

	/** Waits until Claude has answered or asks something. */
	private void settle() {
		for (int i = 0; i < 300 && context.computeOnClient(client -> brain().talk().isBusy()); i++) context.waitTick();
		context.waitTicks(3);
	}

	// Tests

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("grindbrain-key.txt");
	}

	private void key() {
		openScreen("key.grindbrain.open");
		clickButton("Settings");
		context.waitTicks(2);
		check("nothing is sent before there is a key", calls::isEmpty);
		type("Key", "two words");
		clickButton("Save");
		check("nonsense is no key", () -> !Files.exists(file()) && calls.isEmpty());
		type("Key", KEY);
		context.takeScreenshot("key-typed");
		clickButton("Save");
		eventually("it asks which models the key can use", 100, () -> calls.size() == 1 && calls.getFirst().path().equals("/v1/models") && calls.getFirst().key().equals(KEY) && !calls.getFirst().version().isEmpty());
		check("the key is in its own file that only you can read", () -> {
			try {
				return Files.readString(file()).equals(KEY) && PosixFilePermissions.toString(Files.getPosixFilePermissions(file())).equals("rw-------");
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		});
		context.waitTicks(5);
		context.takeScreenshot("key-saved");
		clickButton("Back");
	}

	private void question() {
		reply("end_turn", text("Light **scatters** in the air.\\n\\n\\n\\nBlue the most."));
		ask("why is the sky blue");
		check("shows the answer without markdown", () -> last().equals("Light scatters in the air.\n\nBlue the most.") && lastWho() == Brain.Who.CLAUDE);
		context.takeScreenshot("claude-answer");
		check("asks the newest Opus", () -> sent().get("model").getAsString().equals(NEWEST) && sent().getAsJsonObject("output_config").get("effort").getAsString().equals("medium"));
		check("with the key and a fallback", () -> calls.getLast().key().equals(KEY) && calls.getLast().betas().startsWith("server-side-fallback") && sent().get("fallbacks").getAsString().equals("default"));
		check("without anything the API no longer takes", () -> !sent().has("temperature") && !sent().has("thinking") && !sent().has("tool_choice"));
		check("the question is in it", () -> messages().size() == 1 && messages().getFirst().toString().contains("why is the sky blue") && messages().getFirst().toString().contains("Position "));
		check("no name of yours or the server's", () -> {
			String name = context.computeOnClient(client -> client.player.getGameProfile().name());
			String address = context.computeOnClient(client -> client.getCurrentServer() == null ? "localhost" : client.getCurrentServer().ip);
			return !sent().toString().contains(name) && !sent().toString().contains(address);
		});
		answer("what do I still need");
		check("what the mod knows costs nothing", () -> calls.size() == 2 && last().contains("4 Totem of Undying"));
		reply("end_turn", text("At sunset it is red."));
		ask("ask what do I still need, in a poem");
		check("ask sends it anyway, and the talk goes on", () -> messages().size() == 3 && messages().get(1).get("role").getAsString().equals("assistant") && messages().get(1).toString().contains("**scatters**"));
		check("with what was said in between", () -> messages().getLast().toString().contains("Answered by the mod itself") && messages().getLast().toString().contains("4 Totem of Undying"));
		check("the start stays the same, so it can be cached", () -> calls.get(1).body().get("system").equals(sent().get("system")) && calls.get(1).body().get("tools").equals(sent().get("tools")) && sent().has("cache_control"));
	}

	private void tools() {
		give(new ItemStack(Items.DIAMOND, 5));
		String thought = "{\"type\": \"thinking\", \"thinking\": \"\", \"signature\": \"abc\"}";
		reply("tool_use", thought + "," + text("I look it up.") + "," + use("t1", "get_missing", "{}") + "," + use("t2", "get_surroundings", "{}") + "," + use("t3", "get_storage", "{}") + "," + use("t4", "no_such_tool", "{}") + "," + use("t5", "find_item", "{}"));
		reply("end_turn", text("You need 4 totems."));
		ask("which mob should I hunt tonight");
		check("runs the tools and answers", () -> last().equals("You need 4 totems."));
		JsonArray results = messages().getLast().getAsJsonArray("content");
		results.forEach(result -> System.out.println("RESULT timing " + result));
		check("all results are in one message, in order", () -> objects(results).stream().map(result -> result.get("tool_use_id").getAsString()).toList().equals(List.of("t1", "t2", "t3", "t4", "t5")));
		check("they say what the game says", () -> results.get(0).toString().contains("4 Totem of Undying") && results.get(1).toString().contains("5 Diamond"));
		check("wrong calls are errors", () -> objects(results).get(3).get("is_error").getAsBoolean() && objects(results).get(4).get("is_error").getAsBoolean() && !objects(results).get(0).has("is_error"));
		check("what Claude thought goes back unchanged", () -> messages().get(messages().size() - 2).toString().contains("\"signature\":\"abc\""));
	}

	private boolean isBusy() {
		return context.computeOnClient(client -> GrindWorker.worker().isBusy());
	}

	private void jobs() {
		String work = "{\"jobs\": [{\"job\": \"go_to\", \"place\": \"14 101 8\"}, {\"job\": \"come_back\"}]}";
		reply("tool_use", use("j1", "start_jobs", work));
		ask("run a lap for me please");
		check("asks before it starts", () -> last().equals("Start: go to 14 101 8, then come back here?") && !isBusy());
		context.takeScreenshot("claude-asks");
		reply("end_turn", text("Fine, then not."));
		clickButton("No");
		settle();
		check("no means no", () -> !isBusy() && last().equals("Fine, then not.") && objects(messages().getLast().get("content")).getFirst().get("is_error").getAsBoolean());
		reply("tool_use", use("j2", "start_jobs", work));
		ask("run a lap for me after all");
		reply("end_turn", text("Off you go."));
		clickButton("Yes");
		settle();
		check("yes starts it", () -> isBusy() && screenName().isEmpty() && messages().getLast().toString().contains("Started: go to 14 101 8"));
		check("the rest of the answer comes in chat", () -> last().equals("Off you go."));
		context.takeScreenshot("claude-started");
		reply("tool_use", use("j3", "stop_job", "{}"));
		reply("end_turn", text("It stands still."));
		ask("could you make it halt right now for me please");
		check("Claude can stop it", () -> !isBusy() && last().equals("It stands still."));
		reply("tool_use", use("j4", "set_goal", "{\"kits\": 7}"));
		ask("I think I want a few more of them, seven or so");
		answer("yes");
		reply("end_turn", text("unused"));
		settle();
		check("yes can be typed", () -> context.computeOnClient(client -> KitTracker.tracker().kit().wanted) == 7);
		replies.clear();
		reply("tool_use", use("j5", "start_jobs", work));
		ask("run another lap or two for me");
		check("something else instead of yes drops it", () -> {
			reply("end_turn", text("As you like."));
			ask("tell me a joke instead");
			return !isBusy() && last().equals("As you like.") && messages().getLast().toString().contains("The player cancelled this.");
		});
	}

	private void troubles() {
		int before = calls.size();
		error(429, "rate_limit_error", "1");
		error(529, "overloaded_error", null);
		reply("end_turn", text("Third time lucky."));
		ask("does it try again");
		check("a busy server is asked again", () -> calls.size() == before + 3 && last().equals("Third time lucky."));
		error(429, "rate_limit_error", "3600");
		ask("does it wait an hour");
		check("but it does not wait for ever", () -> last().contains("Try again in 60 minutes") && lastWho() == Brain.Who.PROBLEM);
		error(400, "invalid_request_error", null);
		reply("end_turn", text("Without it then."));
		ask("does every key have fallbacks");
		check("goes on without fallbacks if they are refused", () -> last().equals("Without it then.") && calls.getLast().betas() == null && !sent().has("fallbacks"));
		reply("max_tokens", use("m1", "stop_job", "{}"));
		ask("what about half an answer");
		check("half a tool does not run", () -> last().contains("cut off") && objects(messages().getLast().get("content")).stream().noneMatch(part -> part.has("tool_use_id")));
		reply("refusal", "");
		ask("something bad");
		check("a refusal is said and forgotten", () -> last().contains("does not want to answer") && lastWho() == Brain.Who.PROBLEM);
		reply("end_turn", text("Hello again."));
		ask("hello Claude how was your day");
		check("the next question starts a new talk", () -> messages().size() == 1 && last().equals("Hello again."));
		for (int i = 0; i < 12; i++) reply("tool_use", use("r" + i, "get_waypoints", "{}"));
		int count = calls.size();
		ask("go round in circles please");
		check("does not go round for ever", () -> calls.size() - count == 8 && last().contains("did not finish"));
		replies.clear();
		error(401, "authentication_error", null);
		ask("is the key still good");
		check("a wrong key is explained", () -> last().contains("key is wrong"));
		context.takeScreenshot("claude-troubles");
		error(402, "billing_error", null);
		ask("is there money left on it");
		check("so is an empty account", () -> last().contains("no credit left"));
		check("the key is in no answer", () -> entries().stream().noneMatch(entry -> entry.text().contains(KEY)));
		clickButton("New talk");
	}

	private void remove() {
		clickButton("Settings");
		clickButton("Remove");
		check("Remove deletes the file", () -> !Files.exists(file()));
		context.takeScreenshot("key-removed");
		clickButton("Back");
		int before = calls.size();
		ask("why is grass green");
		check("and nothing is sent any more", () -> calls.size() == before && last().contains("add your own key"));
	}
}
