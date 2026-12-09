/**
 * File Name: OpenRouterTextProvider.java
 * Description: The provider that gets text from real language models through OpenRouter.
 */

package modelrouter.provider.openrouter;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import modelrouter.core.GenerationListener;
import modelrouter.core.GenerationRequest;
import modelrouter.core.Usage;
import modelrouter.provider.ModelProvider;
import modelrouter.provider.ProviderException;
import modelrouter.provider.ProviderResult;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Text from a real language model, through OpenRouter's chat completions endpoint.
 * The answer is streamed: every piece of text goes to the listener as soon as it arrives.
 * This class translates between our ModelProvider interface and OpenRouter's HTTP interface.
 * Reference: OpenRouter documentation, "Streaming" and "Reasoning tokens",
 * https://openrouter.ai/docs/api_reference/streaming.md (read on 12/08/2026).
 */
public final class OpenRouterTextProvider implements ModelProvider {

    private static final Logger LOGGER = LogManager.getLogger(OpenRouterTextProvider.class);
    private static final String DATA_PREFIX = "data:";
    private static final String END_OF_STREAM = "[DONE]";
    private static final int CHARS_PER_TOKEN = 4;

    // The name of this provider, as it is written in the offers of the catalog.
    private final String id;
    private final OpenRouterClient client;

    // The fields we read from one piece of a streamed answer. Everything else is ignored.
    private record Chunk(List<Choice> choices, Tokens usage, Problem error) {}

    private record Choice(Delta delta, Problem error) {}

    private record Delta(String content) {}

    private record Tokens(Long promptTokens, Long completionTokens) {}

    private record Problem(String message) {}

    /**
     * Create the provider.
     *
     * @param id the name of this provider
     * @param client sends the requests to OpenRouter
     * @throws IllegalArgumentException if a value is missing
     */
    public OpenRouterTextProvider(String id, OpenRouterClient client) {
        if (id == null || id.isBlank() || client == null) {
            throw new IllegalArgumentException("an id and a client are required");
        }
        this.id = id;
        this.client = client;
    }

    /**
     * Give the name of this provider.
     *
     * @return the provider id
     */
    @Override
    public String id() {
        return id;
    }

    /**
     * Ask a language model and pass its words on while they arrive.
     *
     * @param upstreamModel OpenRouter's name for the model, for example openai/gpt-6-luna
     * @param request what the user asked for
     * @param listener receives every piece of text as soon as it arrives
     * @return the whole answer and the tokens OpenRouter counted
     * @throws ProviderException if the call fails, before or in the middle of the answer
     */
    @Override
    public ProviderResult generate(String upstreamModel, GenerationRequest request,
                                   GenerationListener listener) throws ProviderException {
        StreamReader reader = new StreamReader(listener);
        client.postForLines("/chat/completions", body(upstreamModel, request), reader);
        return reader.result(request);
    }

    /**
     * Build the JSON OpenRouter expects for a chat request.
     *
     * @param upstreamModel OpenRouter's name for the model
     * @param request what the user asked for
     * @return the request body
     */
    private static JsonObject body(String upstreamModel, GenerationRequest request) {
        JsonArray messages = new JsonArray();
        for (GenerationRequest.Turn turn : request.history()) {
            messages.add(message(turn.fromUser() ? "user" : "assistant", turn.text()));
        }
        messages.add(message("user", request.prompt()));
        // Today's models think before they answer, and the thinking counts as output tokens.
        // Low effort leaves most of the token limit for the visible answer.
        JsonObject reasoning = new JsonObject();
        reasoning.addProperty("effort", "low");
        JsonObject body = new JsonObject();
        body.addProperty("model", upstreamModel);
        body.add("messages", messages);
        // The estimate was made with this limit, so the real cost cannot pass the amount on hold.
        body.addProperty("max_tokens", request.maxOutputTokens());
        body.add("reasoning", reasoning);
        body.addProperty("stream", true);
        return body;
    }

    private static JsonObject message(String role, String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", role);
        message.addProperty("content", content);
        return message;
    }

    /**
     * Reads the lines of one streamed answer.
     * A line that carries data looks like: data: {"choices":[{"delta":{"content":"Hel"}}]}
     */
    private static final class StreamReader implements OpenRouterClient.LineHandler {

        private final GenerationListener listener;
        private final StringBuilder text = new StringBuilder();
        // The token counts arrive in the last piece. Null until then.
        private Tokens usage;

        private StreamReader(GenerationListener listener) {
            this.listener = listener;
        }

        /**
         * Take one line of the stream.
         *
         * @param line the line
         * @throws ProviderException if the line reports an error in the middle of the answer
         */
        @Override
        public void onLine(String line) throws ProviderException {
            // Empty lines separate the pieces; a line that starts with a colon is a comment.
            if (!line.startsWith(DATA_PREFIX)) {
                return;
            }
            String data = line.substring(DATA_PREFIX.length()).trim();
            if (data.isEmpty() || data.equals(END_OF_STREAM)) {
                return;
            }
            Chunk chunk = OpenRouterClient.parse(data, Chunk.class);
            if (chunk.error() != null) {
                throw OpenRouterClient.fail("the answer broke off: " + chunk.error().message(),
                        true);
            }
            if (chunk.usage() != null) {
                usage = chunk.usage();
            }
            if (chunk.choices() == null || chunk.choices().isEmpty()) {
                return;
            }
            Choice choice = chunk.choices().get(0);
            if (choice.error() != null) {
                throw OpenRouterClient.fail("the answer broke off: " + choice.error().message(),
                        true);
            }
            if (choice.delta() != null && choice.delta().content() != null
                    && !choice.delta().content().isEmpty()) {
                text.append(choice.delta().content());
                listener.onChunk(choice.delta().content());
            }
        }

        /**
         * Put the finished answer together.
         *
         * @param request the request, used to guess the tokens if OpenRouter did not count them
         * @return the whole text and the usage
         */
        private ProviderResult result(GenerationRequest request) {
            if (usage == null || usage.promptTokens() == null
                    || usage.completionTokens() == null) {
                LOGGER.warn("no token counts in the answer, guessing them from the length");
                return new ProviderResult(text.toString(), Usage.ofTokens(
                        request.inputChars() / CHARS_PER_TOKEN, text.length() / CHARS_PER_TOKEN));
            }
            return new ProviderResult(text.toString(),
                    Usage.ofTokens(usage.promptTokens(), usage.completionTokens()));
        }

    }

}