package grindbrain.claude;

import static grindbrain.claude.Claude.object;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import grindbrain.claude.Claude.Model;
import grindbrain.claude.Claude.Problem;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/** One talk with Claude: sends what the player says, lets Claude use the tools, and asks the player before anything is started. Only use it on the game's thread. */
public final class Talk {
	private static final int MOST_ROUNDS = 8;
	private static final int MOST_TOKENS = 16_000;
	/** So long that every further question would cost a lot. */
	private static final int LONG_TALK = 120_000;
	private static final String FALLBACK = "server-side-fallback-2026-07-01";

	/** What the talk tells the rest of the mod. */
	public interface Listener {
		void said(String text);

		void wentWrong(String text);

		/** Claude wants to do this. Answer with {@link Talk#answer}. */
		void asks(String text);
	}

	private final Claude claude;
	private final String rules;
	private final List<Tool> tools;
	private final Executor game;
	private final Listener listener;
	private final Supplier<String> model;
	private final Supplier<String> effort;

	private final JsonArray messages = new JsonArray();
	/** Answers to the tools Claude used last, which have to stand first in the next message. */
	private JsonArray results = new JsonArray();
	/** Tools that still have to run. */
	private final List<JsonObject> open = new ArrayList<>();
	private String question;
	private CompletableFuture<?> request;
	/** Goes up when the player cancels, so late answers are ignored. */
	private volatile int turn;
	private int rounds;
	private boolean fallbacks = true;
	private long used;
	private long length;

	/**
	 * @param rules what Claude has to know, always the same
	 * @param game runs something on the game's thread
	 * @param model the id the player chose, or empty
	 */
	public Talk(Claude claude, String rules, List<Tool> tools, Executor game, Listener listener, Supplier<String> model, Supplier<String> effort) {
		this.claude = claude;
		this.rules = rules;
		this.tools = tools;
		this.game = game;
		this.listener = listener;
		this.model = model;
		this.effort = effort;
	}

	/** Whether Claude is thinking. */
	public boolean isBusy() {
		return request != null;
	}

	/** What Claude wants to do and the player has not answered yet, or null. */
	public String question() {
		return question;
	}

	/** Tokens this session, in and out. */
	public long used() {
		return used;
	}

	/** Forgets everything that was said. */
	public void reset() {
		cancel();
		while (!messages.isEmpty()) messages.remove(0);
		results = new JsonArray();
		length = 0;
	}

	/** Stops waiting for an answer. */
	public void cancel() {
		turn++;
		if (request != null) request.cancel(true);
		request = null;
		decline("The player cancelled this.");
	}

	/** @param now what Claude should know about this moment */
	public void ask(String text, String now) {
		cancel();
		if (length > LONG_TALK) reset();
		JsonArray content = results;
		results = new JsonArray();
		content.add(object("type", "text", "text", "<now>\n" + now + "\n</now>\n\n" + text));
		messages.add(object("role", "user", "content", content));
		rounds = 0;
		send();
	}

	/** The player's answer to {@link #question}. */
	public void answer(boolean yes) {
		if (question == null) return;
		if (yes) {
			question = null;
			use(open.removeFirst());
			work();
		} else {
			decline("The player said no.");
			messages.add(object("role", "user", "content", results));
			results = new JsonArray();
			send();
		}
	}

	private void decline(String why) {
		question = null;
		for (JsonObject use : open) result(use, why, true);
		open.clear();
	}

	private void send() {
		int mine = turn;
		CompletableFuture<JsonObject> answer = claude.models().thenComposeAsync(models -> {
			if (mine != turn) throw new CancellationException();
			return claude.message(body(Claude.pick(models, model.get())), fallbacks ? FALLBACK : "", () -> mine == turn);
		}, game);
		request = answer;
		answer.whenCompleteAsync((reply, error) -> {
			if (mine != turn) return;
			request = null;
			if (error == null) hear(reply);
			else failed(error instanceof CompletionException && error.getCause() != null ? error.getCause() : error);
		}, game);
	}

	private JsonObject body(Model chosen) {
		JsonArray list = new JsonArray();
		for (Tool tool : tools) list.add(object("name", tool.name(), "description", tool.description(), "input_schema", tool.schema()));
		// Everything up to here stays the same from question to question, so the server can remember it.
		JsonObject body = object("model", chosen.id(), "max_tokens", MOST_TOKENS, "cache_control", object("type", "ephemeral"), "system", rules, "tools", list, "messages", messages.deepCopy());
		if (chosen.efforts().contains(effort.get())) body.add("output_config", object("effort", effort.get()));
		// If Claude declines a harmless question by mistake, another model gets it.
		if (fallbacks) body.addProperty("fallbacks", "default");
		return body;
	}

	private void failed(Throwable error) {
		Problem problem = error instanceof Problem known ? known : new Problem(0, "Something went wrong here: " + error);
		if (problem.status == 400 && fallbacks) {
			// Not every key or model has this feature.
			fallbacks = false;
			send();
			return;
		}
		listener.wentWrong(problem.getMessage());
		if (problem.status == 400 || problem.status == 413) {
			// Otherwise every further question would fail in the same way.
			reset();
			fallbacks = true;
		}
		if (problem.status == 404) claude.forgetModels();
	}

	private void hear(JsonObject reply) {
		if (reply.get("usage") instanceof JsonObject usage) {
			length = number(usage, "input_tokens") + number(usage, "cache_read_input_tokens") + number(usage, "cache_creation_input_tokens") + number(usage, "output_tokens");
			used += length;
		}
		String why = reply.get("stop_reason") instanceof JsonElement reason && reason.isJsonPrimitive() ? reason.getAsString() : "";
		JsonArray content = reply.get("content") instanceof JsonArray list ? list : new JsonArray();
		if (why.equals("refusal")) {
			// It would refuse everything after it too.
			reset();
			listener.wentWrong("Claude does not want to answer that. The next question starts a new talk.");
			return;
		}
		if (why.equals("schema_enforcement_failed")) {
			if (++rounds < MOST_ROUNDS) send();
			else listener.wentWrong("Claude got mixed up. Ask again.");
			return;
		}
		StringBuilder text = new StringBuilder();
		open.clear();
		for (JsonElement element : content) {
			JsonObject block = element.getAsJsonObject();
			switch (block.get("type").getAsString()) {
				case "text" -> text.append(block.get("text").getAsString());
				case "tool_use" -> open.add(block);
				default -> {}
			}
		}
		// Half a tool must not run, and one that is never answered may not stay in the talk.
		if (!why.equals("tool_use") && !open.isEmpty()) {
			open.clear();
			listener.wentWrong("Claude's answer was cut off. Ask for less at once.");
			return;
		}
		if (!content.isEmpty()) messages.add(object("role", "assistant", "content", content));
		if (!text.toString().isBlank()) listener.said(plain(text.toString()) + (why.equals("max_tokens") ? " ..." : ""));
		else if (!why.equals("tool_use") && !why.equals("pause_turn")) listener.wentWrong("Claude had nothing to say.");
		if (why.equals("pause_turn") && ++rounds < MOST_ROUNDS) send();
		else if (why.equals("tool_use")) work();
	}

	private static long number(JsonObject json, String name) {
		return json.has(name) && json.get(name).isJsonPrimitive() ? json.get(name).getAsLong() : 0;
	}

	/** The game shows no bold and no headings. */
	private static String plain(String text) {
		return text.replace("**", "").replace("`", "").replaceAll("(?m)^#+ ", "").replaceAll("\n{3,}", "\n\n").strip();
	}

	/** Runs the tools until one needs a yes, then sends the results. */
	private void work() {
		while (!open.isEmpty()) {
			JsonObject use = open.getFirst();
			Tool tool = tool(use);
			if (tool != null && tool.ask() != null) {
				try {
					question = tool.ask().apply(input(use));
				} catch (IllegalArgumentException e) {
					result(open.removeFirst(), e.getMessage(), true);
					continue;
				}
				listener.asks(question);
				return;
			}
			use(open.removeFirst());
		}
		if (++rounds >= MOST_ROUNDS) {
			// The results stay for the next question.
			listener.wentWrong("Claude looked up a lot and did not finish. Ask again, or ask for something smaller.");
			return;
		}
		messages.add(object("role", "user", "content", results));
		results = new JsonArray();
		send();
	}

	private Tool tool(JsonObject use) {
		return tools.stream().filter(tool -> tool.name().equals(use.get("name").getAsString())).findFirst().orElse(null);
	}

	private static JsonObject input(JsonObject use) {
		return use.get("input") instanceof JsonObject input ? input : new JsonObject();
	}

	private void use(JsonObject use) {
		Tool tool = tool(use);
		try {
			if (tool == null) result(use, "There is no such tool.", true);
			else result(use, tool.run().apply(input(use)), false);
		} catch (IllegalArgumentException e) {
			result(use, e.getMessage(), true);
		}
	}

	private void result(JsonObject use, String text, boolean wrong) {
		JsonObject result = object("type", "tool_result", "tool_use_id", use.get("id").getAsString(), "content", text);
		if (wrong) result.addProperty("is_error", true);
		results.add(result);
	}
}
