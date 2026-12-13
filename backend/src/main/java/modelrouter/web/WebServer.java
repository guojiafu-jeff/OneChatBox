/**
 * File Name: WebServer.java
 * Description: The HTTP service: lets the chat page in the browser use the GenerationService.
 */

package modelrouter.web;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import modelrouter.GenerationService;
import modelrouter.catalog.ModelSpec;
import modelrouter.catalog.PerImagePricing;
import modelrouter.catalog.PerSecondPricing;
import modelrouter.catalog.PerTokenPricing;
import modelrouter.catalog.PricingRule;
import modelrouter.core.GenerationListener;
import modelrouter.core.GenerationRequest;
import modelrouter.core.GenerationResult;
import modelrouter.core.Modality;
import modelrouter.core.Money;
import modelrouter.core.Tier;
import modelrouter.media.MediaStore;
import modelrouter.wallet.BudgetPolicy;
import modelrouter.wallet.LedgerEntry;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The HTTP service in front of the GenerationService.
 * It translates in both directions and decides nothing: a request from the page becomes one call
 * of the facade, and the result goes back as JSON. Text and progress are sent while they arrive.
 * The server only listens on this computer, and there is one user.
 */
public final class WebServer {

    private static final Logger LOGGER = LogManager.getLogger(WebServer.class);
    // serializeNulls: a missing value is written as null instead of being left out.
    private static final Gson GSON = new GsonBuilder().serializeNulls().create();
    private static final int OK = 200;
    private static final int BAD_REQUEST = 400;
    private static final int WRONG_METHOD = 405;
    private static final int WRONG_TYPE = 415;
    private static final int SERVER_ERROR = 500;
    private static final int NOT_ANSWERED_YET = -1;
    private static final int STREAMED = 0;
    // A chat answer may be longer than the 1024 tokens a request allows by default.
    private static final int MAX_OUTPUT_TOKENS = 2000;
    private static final int MAX_IMAGES = 4;
    private static final String QUOTE_PROMPT = "quote";

    private final GenerationService service;
    private final String userId;
    private final boolean live;
    private final List<Integer> videoDurations;
    private final HttpServer server;
    private final ExecutorService workers;

    // What the page sends. A field the page left out is null.
    private record TopUpBody(String amount) {}

    private record PolicyBody(String confirmAbove, String spendingLimit, Integer windowHours) {}

    private record TurnBody(Boolean fromUser, String text) {}

    private record GenerateBody(String modality, String tier, String model, String prompt,
                                List<TurnBody> history, Integer imageCount, Integer durationSeconds,
                                Boolean confirmed) {}

    // What the page receives. An amount comes twice: as text to show and in micro-dollars.
    private record ErrorView(String error) {}

    private record PolicyView(String confirmAbove, long confirmAboveMicros, String spendingLimit,
                              long spendingLimitMicros, long windowHours) {}

    private record ModelView(String id, String name, String modality, String tier, String price) {}

    private record EntryView(long time, String type, String amount, long amountMicros,
                             String model, String provider) {}

    private record StateView(String user, boolean live, String balance, long balanceMicros,
                             PolicyView policy, List<ModelView> models, List<Integer> videoDurations,
                             List<EntryView> ledger) {}

    private record QuoteView(boolean available, String quote, Long quoteMicros,
                             Boolean needsConfirmation) {}

    private record ResultView(String status, String reason, String model, String modelName,
                              String provider, String output, String cost, long costMicros, String balance,
                              long balanceMicros) {}

    /**
     * Create the server. It does not listen yet; call start for that.
     *
     * @param service the entry point of the application
     * @param userId the one user of this server
     * @param webRoot the folder with the files of the chat page
     * @param mediaRoot the folder with the generated pictures and videos
     * @param live true when real providers are registered; the page shows a note when it is false
     * @param videoDurations the video lengths, in seconds, that the page may offer
     * @throws IOException if the server cannot be created
     * @throws IllegalArgumentException if a value is missing
     */
    public WebServer(GenerationService service, String userId, Path webRoot, Path mediaRoot,
                     boolean live, List<Integer> videoDurations) throws IOException {
        if (service == null || userId == null || webRoot == null || mediaRoot == null
                || videoDurations == null || videoDurations.isEmpty()) {
            throw new IllegalArgumentException("all values are required");
        }
        this.service = service;
        this.userId = userId;
        this.live = live;
        this.videoDurations = List.copyOf(videoDurations);
        this.workers = Executors.newCachedThreadPool();
        this.server = HttpServer.create();
        server.setExecutor(workers);
        server.createContext("/api/state", api("GET", this::state));
        server.createContext("/api/topup", api("POST", this::topUp));
        server.createContext("/api/policy", api("POST", this::policy));
        server.createContext("/api/quote", api("POST", this::quote));
        server.createContext("/api/generate", api("POST", this::generate));
        server.createContext(MediaStore.ADDRESS_PREFIX,
                new StaticFiles(MediaStore.ADDRESS_PREFIX, mediaRoot));
        server.createContext("/", new StaticFiles("/", webRoot));
    }

    /**
     * Start listening. Only programs on this computer can connect.
     *
     * @param port the port to listen on; 0 lets the system pick a free one
     * @throws IOException if the port is taken
     */
    public void start(int port) throws IOException {
        server.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.start();
    }

    /**
     * Tell which port the server listens on.
     *
     * @return the port
     */
    public int port() {
        return server.getAddress().getPort();
    }

    /**
     * Stop listening and end the worker threads.
     */
    public void stop() {
        server.stop(0);
        workers.shutdownNow();
    }

    /**
     * Wrap the work of one address with the checks every address needs.
     * A problem with what the page sent is answered with status 400 and a message.
     * A failure on our side, for example a database that cannot be written, is written to the
     * log and answered with status 500.
     *
     * @param method the HTTP method this address accepts
     * @param call the work itself
     * @return a handler the HTTP server can call
     */
    private HttpHandler api(String method, HttpHandler call) {
        return exchange -> {
            try (exchange) {
                try {
                    if (!method.equals(exchange.getRequestMethod())) {
                        sendJson(exchange, WRONG_METHOD, new ErrorView("use " + method + " here"));
                    } else if (method.equals("POST") && !sendsJson(exchange)) {
                        // A page of another web site cannot send this type without permission,
                        // so no other site can spend the balance while this server runs.
                        sendJson(exchange, WRONG_TYPE, new ErrorView("send application/json"));
                    } else {
                        call.handle(exchange);
                    }
                } catch (IllegalArgumentException | ArithmeticException e) {
                    sendJson(exchange, BAD_REQUEST, new ErrorView(String.valueOf(e.getMessage())));
                } catch (RuntimeException e) {
                    // The page did nothing wrong. The details go to the log, not to the page.
                    LOGGER.error("{} {} failed", method, exchange.getRequestURI().getPath(), e);
                    if (exchange.getResponseCode() == NOT_ANSWERED_YET) {
                        sendJson(exchange, SERVER_ERROR,
                                new ErrorView("the server could not do this, please try again"));
                    }
                }
            }
        };
    }

    private static boolean sendsJson(HttpExchange exchange) {
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        return type != null && type.startsWith("application/json");
    }

    /**
     * GET /api/state: everything the page shows that is not a chat message.
     *
     * @param exchange the request and the way to answer it
     * @throws IOException if the answer cannot be written
     */
    private void state(HttpExchange exchange) throws IOException {
        sendJson(exchange, OK, stateView());
    }

    /**
     * POST /api/topup: add money to the wallet. There is no real payment behind it.
     *
     * @param exchange the request and the way to answer it
     * @throws IOException if the answer cannot be written
     */
    private void topUp(HttpExchange exchange) throws IOException {
        TopUpBody body = read(exchange, TopUpBody.class);
        service.topUp(userId, money(body.amount(), "amount"));
        sendJson(exchange, OK, stateView());
    }

    /**
     * POST /api/policy: change the confirmation line and the spending limit.
     *
     * @param exchange the request and the way to answer it
     * @throws IOException if the answer cannot be written
     */
    private void policy(HttpExchange exchange) throws IOException {
        PolicyBody body = read(exchange, PolicyBody.class);
        if (body.windowHours() == null) {
            throw new IllegalArgumentException("windowHours is required");
        }
        service.updateBudgetPolicy(userId, new BudgetPolicy(
                money(body.confirmAbove(), "confirmAbove"),
                money(body.spendingLimit(), "spendingLimit"),
                Duration.ofHours(body.windowHours())));
        sendJson(exchange, OK, stateView());
    }

    /**
     * POST /api/quote: what a request would cost, without running it.
     * The answer also tells whether the price is above the confirmation line. That is only a hint
     * for the page; whether a request really has to be confirmed is decided by the chain.
     *
     * @param exchange the request and the way to answer it
     * @throws IOException if the answer cannot be written
     */
    private void quote(HttpExchange exchange) throws IOException {
        GenerationRequest request = toRequest(read(exchange, GenerateBody.class), QUOTE_PROMPT);
        Optional<Money> quote = service.quote(request);
        if (quote.isEmpty()) {
            sendJson(exchange, OK, new QuoteView(false, null, null, null));
            return;
        }
        boolean needsConfirmation =
                quote.get().isMoreThan(service.budgetPolicyOf(userId).confirmAbove());
        sendJson(exchange, OK, new QuoteView(true, quote.get().toString(), quote.get().micros(),
                needsConfirmation));
    }

    /**
     * POST /api/generate: run one request through the chain.
     * The answer is a stream of events: "chunk" for a piece of text, "progress" for a step of a
     * long job, and at the end exactly one "result".
     *
     * @param exchange the request and the way to answer it
     * @throws IOException if the stream cannot be opened
     */
    private void generate(HttpExchange exchange) throws IOException {
        GenerationRequest request = toRequest(read(exchange, GenerateBody.class), null);
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(OK, STREAMED);
        EventStream events = new EventStream(exchange.getResponseBody());
        GenerationResult result;
        try {
            result = service.generate(request, events);
        } catch (RuntimeException e) {
            // The status line is already sent, so the page hears about the crash as a result.
            LOGGER.error("the request crashed", e);
            result = GenerationResult.failed(GenerationResult.Reason.PROVIDERS_UNAVAILABLE);
        }
        LOGGER.info("{} -> {} model={} provider={} cost={} reason={}", request.modality(),
                result.status(), result.modelId(), result.providerId(), result.cost(),
                result.reason());
        events.send("result", resultView(result));
    }

    /**
     * Turn what the page sent into a request, with the Builder.
     * The Builder checks the values; a wrong one becomes an IllegalArgumentException here and a
     * 400 answer in api().
     *
     * @param body what the page sent
     * @param promptIfMissing the prompt to use when the page sent none (a quote needs no prompt)
     * @return the request
     */
    private GenerationRequest toRequest(GenerateBody body, String promptIfMissing) {
        if (body.modality() == null) {
            throw new IllegalArgumentException("modality is required");
        }
        Modality modality = choice(Modality.class, body.modality(), "modality");
        String prompt = body.prompt() == null ? promptIfMissing : body.prompt();
        GenerationRequest.Builder builder = GenerationRequest.builder(userId, modality, prompt)
                .confirmed(Boolean.TRUE.equals(body.confirmed()));
        if (body.tier() != null) {
            builder.tier(choice(Tier.class, body.tier(), "tier"));
        }
        if (body.model() != null) {
            builder.model(body.model());
        }
        if (modality == Modality.TEXT) {
            builder.maxOutputTokens(MAX_OUTPUT_TOKENS);
            addHistory(builder, body.history());
        } else if (modality == Modality.IMAGE) {
            int count = body.imageCount() == null ? 1 : body.imageCount();
            if (count > MAX_IMAGES) {
                throw new IllegalArgumentException("at most " + MAX_IMAGES + " images per request");
            }
            builder.imageCount(count);
        } else {
            int seconds = body.durationSeconds() == null
                    ? videoDurations.get(0) : body.durationSeconds();
            if (!videoDurations.contains(seconds)) {
                throw new IllegalArgumentException(
                        "durationSeconds must be one of " + videoDurations);
            }
            builder.durationSeconds(seconds);
        }
        return builder.build();
    }

    private static void addHistory(GenerationRequest.Builder builder, List<TurnBody> history) {
        if (history == null) {
            return;
        }
        for (TurnBody turn : history) {
            if (turn == null || turn.text() == null) {
                throw new IllegalArgumentException("every turn of the history needs a text");
            }
            builder.addTurn(Boolean.TRUE.equals(turn.fromUser()), turn.text());
        }
    }

    /**
     * Collect the wallet, the rules, the models and the ledger for the page.
     *
     * @return the state as the page receives it
     */
    private StateView stateView() {
        List<ModelView> models = new ArrayList<>();
        for (ModelSpec model : service.models()) {
            models.add(new ModelView(model.id(), model.displayName(), model.modality().name(),
                    model.tier().name(), priceOf(model.pricing())));
        }
        List<EntryView> ledger = new ArrayList<>();
        for (LedgerEntry entry : service.ledgerOf(userId)) {
            ledger.add(new EntryView(entry.timeMillis(), entry.type().name(),
                    entry.amount().toString(), entry.amount().micros(), entry.modelId(),
                    entry.providerId()));
        }
        BudgetPolicy policy = service.budgetPolicyOf(userId);
        PolicyView policyView = new PolicyView(policy.confirmAbove().toString(),
                policy.confirmAbove().micros(), policy.spendingLimit().toString(),
                policy.spendingLimit().micros(), policy.limitWindow().toHours());
        Money balance = service.balanceOf(userId);
        return new StateView(userId, live, balance.toString(), balance.micros(), policyView,
                models, videoDurations, ledger);
    }

    private ResultView resultView(GenerationResult result) {
        Money balance = service.balanceOf(userId);
        return new ResultView(result.status().name(),
                result.reason() == null ? null : result.reason().name(), result.modelId(),
                nameOf(result.modelId()), result.providerId(), result.output(),
                result.cost().toString(), result.cost().micros(), balance.toString(),
                balance.micros());
    }

    private String nameOf(String modelId) {
        for (ModelSpec model : service.models()) {
            if (model.id().equals(modelId)) {
                return model.displayName();
            }
        }
        return null;
    }

    /**
     * Describe a price in words, for the model buttons of the page.
     *
     * @param pricing the pricing rule of a model
     * @return for example "$0.02 per image"
     */
    private static String priceOf(PricingRule pricing) {
        if (pricing instanceof PerTokenPricing perToken) {
            return perToken.inputPerMillion() + " in / " + perToken.outputPerMillion()
                    + " out per 1M tokens";
        }
        if (pricing instanceof PerImagePricing perImage) {
            return perImage.perImage() + " per image";
        }
        if (pricing instanceof PerSecondPricing perSecond) {
            return perSecond.perSecond() + " per second";
        }
        return "";
    }

    /**
     * Find the enum constant with a name, for example Modality.TEXT for "TEXT".
     *
     * @param type the enum
     * @param value the name the page sent
     * @param name what the value is called in the request, for the error message
     * @param <E> the enum type
     * @return the constant
     * @throws IllegalArgumentException if the enum has no constant with this name
     */
    private static <E extends Enum<E>> E choice(Class<E> type, String value, String name) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    name + " must be one of " + List.of(type.getEnumConstants()));
        }
    }

    private static Money money(String dollars, String name) {
        if (dollars == null) {
            throw new IllegalArgumentException(name + " is required");
        }
        try {
            return Money.ofDollars(dollars.trim());
        } catch (NumberFormatException | ArithmeticException e) {
            throw new IllegalArgumentException(name + " is not an amount in dollars: " + dollars);
        }
    }

    private static <T> T read(HttpExchange exchange, Class<T> type) throws IOException {
        String text = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        try {
            T body = GSON.fromJson(text, type);
            if (body == null) {
                throw new IllegalArgumentException("the request has no body");
            }
            return body;
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("the body is not the JSON this address expects");
        }
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload)
            throws IOException {
        byte[] bytes = GSON.toJson(payload).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    /**
     * Sends events to the page while a request is running.
     * It is the listener of the request: every piece of text and every progress message is
     * written to the open answer at once, in the Server-Sent Events format.
     */
    private static final class EventStream implements GenerationListener {

        private final OutputStream out;
        // False once the browser has gone away. The request still runs to its end.
        private boolean open = true;

        private EventStream(OutputStream out) {
            this.out = out;
        }

        @Override
        public void onChunk(String text) {
            send("chunk", Map.of("text", text));
        }

        @Override
        public void onProgress(String message) {
            send("progress", Map.of("message", message));
        }

        /**
         * Write one event and push it out immediately.
         *
         * @param event the name of the event
         * @param payload the data of the event, written as JSON
         */
        private void send(String event, Object payload) {
            if (!open) {
                return;
            }
            String text = "event: " + event + "\ndata: " + GSON.toJson(payload) + "\n\n";
            try {
                out.write(text.getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (IOException e) {
                // The tab was closed. Stop writing, but let the request finish and be billed.
                open = false;
            }
        }

    }

}
