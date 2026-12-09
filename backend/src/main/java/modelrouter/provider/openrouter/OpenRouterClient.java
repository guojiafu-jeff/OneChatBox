/**
 * File Name: OpenRouterClient.java
 * Description: Sends HTTP requests to OpenRouter and turns every failure into a ProviderException.
 */

package modelrouter.provider.openrouter;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import modelrouter.provider.ProviderException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The one class that talks HTTP with OpenRouter.
 * The three OpenRouter providers share it: it adds the API key, sends the request, checks the
 * status and reads the JSON. Whatever goes wrong leaves this class as a ProviderException.
 * Reference: OpenRouter documentation, "Authentication" and "Errors and debugging",
 * https://openrouter.ai/docs/api_reference/errors-and-debugging.md (read on 12/08/2026).
 */
public final class OpenRouterClient {

    /** Where OpenRouter's API lives. */
    public static final String DEFAULT_BASE_URL = "https://openrouter.ai/api/v1";

    private static final Logger LOGGER = LogManager.getLogger(OpenRouterClient.class);
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration ANSWER_TIMEOUT = Duration.ofMinutes(5);
    private static final int MAX_MESSAGE_LENGTH = 300;
    private static final int OK_FROM = 200;
    private static final int OK_BELOW = 300;
    private static final int BAD_REQUEST = 400;
    private static final int FORBIDDEN = 403;
    private static final int TOO_LARGE = 413;
    // OpenRouter writes prompt_tokens; this setting lets a record component be named promptTokens.
    private static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES).create();

    // The start of every address a request may go to. Never changes.
    private final String baseUrl;
    // The secret that pays for the calls. It only ever leaves in the Authorization header.
    private final String apiKey;
    private final HttpClient http;

    /**
     * Receives the lines of a streamed answer one by one.
     */
    @FunctionalInterface
    public interface LineHandler {

        /**
         * Take one line of the answer.
         *
         * @param line the line, without its line break
         * @throws ProviderException if the line shows that the call failed
         */
        void onLine(String line) throws ProviderException;

    }

    private record ErrorEnvelope(ErrorBody error) {}

    private record ErrorBody(String message) {}

    /**
     * Create a client.
     *
     * @param baseUrl the start of every address, normally DEFAULT_BASE_URL
     * @param apiKey the OpenRouter API key
     * @throws IllegalArgumentException if a value is missing or blank
     */
    public OpenRouterClient(String baseUrl, String apiKey) {
        if (baseUrl == null || baseUrl.isBlank() || apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException("a base url and an API key are required");
        }
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
    }

    /**
     * Send a JSON body and wait for the whole JSON answer.
     *
     * @param path the part of the address after the base url, for example /images
     * @param body the JSON to send
     * @param answerType the record that describes the fields we read from the answer
     * @param <T> the type of the answer
     * @return the answer
     * @throws ProviderException if the call fails or the answer cannot be read
     */
    public <T> T postJson(String path, JsonObject body, Class<T> answerType)
            throws ProviderException {
        HttpResponse<String> response =
                send(post(path, body), HttpResponse.BodyHandlers.ofString());
        requireSuccess(response.statusCode(), response.body());
        return parse(response.body(), answerType);
    }

    /**
     * Send a JSON body and hand the answer over line by line while it is still arriving.
     * This is how streamed text is read.
     *
     * @param path the part of the address after the base url
     * @param body the JSON to send
     * @param handler receives every line as soon as it is here
     * @throws ProviderException if the call fails, or if the handler reports a failure
     */
    public void postForLines(String path, JsonObject body, LineHandler handler)
            throws ProviderException {
        HttpResponse<InputStream> response =
                send(post(path, body), HttpResponse.BodyHandlers.ofInputStream());
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            if (!isSuccess(response.statusCode())) {
                StringBuilder text = new StringBuilder();
                for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                    text.append(line);
                }
                requireSuccess(response.statusCode(), text.toString());
            }
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                handler.onLine(line);
            }
        } catch (IOException e) {
            throw fail("the connection to OpenRouter broke: " + e.getMessage(), true);
        }
    }

    /**
     * Fetch a JSON document from an address OpenRouter handed out.
     *
     * @param url the whole address
     * @param answerType the record that describes the fields we read from the answer
     * @param <T> the type of the answer
     * @return the answer
     * @throws ProviderException if the call fails or the answer cannot be read
     */
    public <T> T getJson(String url, Class<T> answerType) throws ProviderException {
        HttpResponse<String> response =
                send(to(url).GET().build(), HttpResponse.BodyHandlers.ofString());
        requireSuccess(response.statusCode(), response.body());
        return parse(response.body(), answerType);
    }

    /**
     * Fetch the bytes behind an address OpenRouter handed out, for example a finished video.
     *
     * @param url the whole address
     * @return the bytes
     * @throws ProviderException if the call fails
     */
    public byte[] getBytes(String url) throws ProviderException {
        HttpResponse<byte[]> response =
                send(to(url).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        requireSuccess(response.statusCode(),
                new String(response.body(), StandardCharsets.UTF_8));
        return response.body();
    }

    /**
     * Read a piece of JSON into a record.
     *
     * @param json the text
     * @param type the record that describes the fields we read
     * @param <T> the type of the result
     * @return the record
     * @throws ProviderException if the text is not the JSON we expect
     */
    public static <T> T parse(String json, Class<T> type) throws ProviderException {
        try {
            T value = GSON.fromJson(json, type);
            if (value == null) {
                throw fail("OpenRouter sent an empty answer", true);
            }
            return value;
        } catch (JsonParseException e) {
            throw fail("OpenRouter sent something that is not the JSON we expect", true);
        }
    }

    /**
     * Start a POST request that carries a JSON body.
     *
     * @param path the part of the address after the base url
     * @param body the JSON to send
     * @return the request, ready to send
     * @throws ProviderException if the address is not usable
     */
    private HttpRequest post(String path, JsonObject body) throws ProviderException {
        return to(baseUrl + path)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
    }

    /**
     * Start a request to an address and put the API key on it.
     * The key is only added for addresses below the base url, so that an address taken from an
     * answer can never send the key somewhere else.
     *
     * @param url the whole address
     * @return a request builder with the key and the timeout already set
     * @throws ProviderException if the address is outside the base url or malformed
     */
    private HttpRequest.Builder to(String url) throws ProviderException {
        if (url == null || !url.startsWith(baseUrl + "/")) {
            throw fail("refusing to send the API key to an address outside " + baseUrl, true);
        }
        try {
            return HttpRequest.newBuilder(URI.create(url))
                    .timeout(ANSWER_TIMEOUT)
                    .header("Authorization", "Bearer " + apiKey);
        } catch (IllegalArgumentException e) {
            throw fail("not a usable address: " + url, true);
        }
    }

    /**
     * Send a request and wait for the answer.
     *
     * @param request the request
     * @param handler how the body of the answer is read
     * @param <T> the type of the body
     * @return the answer
     * @throws ProviderException if OpenRouter cannot be reached in time
     */
    private <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler)
            throws ProviderException {
        try {
            return http.send(request, handler);
        } catch (IOException e) {
            throw fail("cannot reach OpenRouter: " + e, true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw fail("interrupted while waiting for OpenRouter", true);
        }
    }

    /**
     * Turn an error status into an exception.
     * 400, 403 and 413 mean the request itself is the problem (bad parameter, flagged content, too
     * long): no other provider would accept it either. Everything else (bad key, no credits, rate
     * limit, outage) is a problem on the provider's side.
     *
     * @param status the HTTP status of the answer
     * @param body the body of the answer
     * @throws ProviderException if the status is not a success
     */
    private static void requireSuccess(int status, String body) throws ProviderException {
        if (isSuccess(status)) {
            return;
        }
        boolean requestIsTheProblem =
                status == BAD_REQUEST || status == FORBIDDEN || status == TOO_LARGE;
        throw fail("HTTP " + status + ": " + messageIn(body), !requestIsTheProblem);
    }

    private static boolean isSuccess(int status) {
        return status >= OK_FROM && status < OK_BELOW;
    }

    /**
     * Find the readable message in an error body.
     * OpenRouter's errors look like {"error": {"code": 402, "message": "..."}}.
     *
     * @param body the body of the answer
     * @return the message, or the start of the body when it has another shape
     */
    private static String messageIn(String body) {
        try {
            ErrorEnvelope envelope = GSON.fromJson(body, ErrorEnvelope.class);
            if (envelope != null && envelope.error() != null
                    && envelope.error().message() != null) {
                return envelope.error().message();
            }
        } catch (JsonParseException e) {
            // Not JSON: show the raw text instead.
        }
        return body.length() > MAX_MESSAGE_LENGTH
                ? body.substring(0, MAX_MESSAGE_LENGTH) + "..." : body;
    }

    /**
     * Write the failure to the log and build the exception for it.
     * The chain only keeps the kind of a failure, so the log is where the reason can be read.
     *
     * @param message what went wrong. Never contains the API key.
     * @param retryable true when another provider may succeed
     * @return the exception to throw
     */
    static ProviderException fail(String message, boolean retryable) {
        LOGGER.warn("OpenRouter call failed: {}", message);
        return new ProviderException(message, retryable);
    }

}