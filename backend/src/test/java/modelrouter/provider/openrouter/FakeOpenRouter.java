/**
 * File Name: FakeOpenRouter.java
 * Description: A small HTTP server that plays OpenRouter in the tests, so that no test costs money.
 */

package modelrouter.provider.openrouter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Stands in for OpenRouter in the tests.
 * A test prepares the answers in the order it expects the calls; the server hands them out one
 * per call and remembers every call it received, so the test can look at what was really sent.
 */
final class FakeOpenRouter {

    /** The key the tests use. It is not a real key. */
    static final String KEY = "test-key";

    private static final int NOTHING_PREPARED = 500;

    private final HttpServer server;
    private final Deque<Answer> answers = new ArrayDeque<>();
    private final List<Call> calls = new ArrayList<>();

    /** One request the server received. */
    record Call(String method, String path, String authorization, String body) {}

    private record Answer(int status, byte[] body) {}

    /**
     * Start the server on a free port of this computer.
     *
     * @throws IOException if the server cannot start
     */
    FakeOpenRouter() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    /**
     * Tell where this server listens, in the form the client expects.
     *
     * @return the base url, for example http://127.0.0.1:51234/api/v1
     */
    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1";
    }

    /**
     * Create a client that talks to this server.
     *
     * @return the client
     */
    OpenRouterClient client() {
        return new OpenRouterClient(baseUrl(), KEY);
    }

    /**
     * Prepare the answer to the next call that has no answer yet.
     *
     * @param status the HTTP status to answer with
     * @param body the body to answer with
     */
    synchronized void willAnswer(int status, String body) {
        willAnswer(status, body.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Prepare an answer whose body is not text, for example a video file.
     *
     * @param status the HTTP status to answer with
     * @param body the body to answer with
     */
    synchronized void willAnswer(int status, byte[] body) {
        answers.addLast(new Answer(status, body.clone()));
    }

    /**
     * Give the calls received so far, oldest first.
     *
     * @return a copy of the list
     */
    synchronized List<Call> calls() {
        return List.copyOf(calls);
    }

    /**
     * Stop the server.
     */
    void stop() {
        server.stop(0);
    }

    private synchronized void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            calls.add(new Call(exchange.getRequestMethod(), exchange.getRequestURI().toString(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            if (answers.isEmpty()) {
                willAnswer(NOTHING_PREPARED, "no answer prepared");
            }
            Answer answer = answers.removeFirst();
            exchange.sendResponseHeaders(answer.status(), answer.body().length);
            exchange.getResponseBody().write(answer.body());
        }
    }

}
