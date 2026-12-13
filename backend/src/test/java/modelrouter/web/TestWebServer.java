/**
 * File Name: TestWebServer.java
 * Description: Tests of the HTTP service: real HTTP requests against a server on a free port.
 */

package modelrouter.web;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import modelrouter.GenerationService;
import modelrouter.catalog.ModelCatalog;
import modelrouter.catalog.ModelSpec;
import modelrouter.catalog.PerImagePricing;
import modelrouter.catalog.PerSecondPricing;
import modelrouter.catalog.PerTokenPricing;
import modelrouter.core.Modality;
import modelrouter.core.Money;
import modelrouter.core.Tier;
import modelrouter.provider.ProviderRegistry;
import modelrouter.provider.SimulatedProvider;
import modelrouter.wallet.Accounts;
import modelrouter.wallet.BreakableLedger;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Tests of WebServer.
 * Every test starts a real server on a free port, with a simulated provider behind it, and
 * talks to it over HTTP the way the chat page does.
 */
public class TestWebServer {

    private static final String USER = "jeff";
    private static final String JSON = "application/json";
    private static final int OK = 200;
    private static final int SERVER_ERROR = 500;

    /** A folder of its own for every test. */
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private final HttpClient browser = HttpClient.newHttpClient();
    private BreakableLedger ledger;
    private GenerationService service;
    private WebServer server;

    /**
     * Before every test: one model for text, one for pictures and one for video, a user with
     * five dollars, a page folder with an index.html and a media folder with one file. Next to
     * the media folder lies a file that must never be served.
     *
     * @throws IOException if the folders or the server cannot be created
     */
    @Before
    public void setUp() throws IOException {
        ProviderRegistry providers = new ProviderRegistry(System::currentTimeMillis);
        providers.register(new SimulatedProvider("alpha"));
        ModelCatalog catalog = new ModelCatalog()
                .add(new ModelSpec("text-balanced", "Text B", Modality.TEXT, Tier.BALANCED,
                        new PerTokenPricing(Money.ofDollars("3"), Money.ofDollars("15")),
                        List.of(new ModelSpec.Offer("alpha", "a-text"))))
                .add(new ModelSpec("image-balanced", "Image B", Modality.IMAGE, Tier.BALANCED,
                        new PerImagePricing(Money.ofDollars("0.02")),
                        List.of(new ModelSpec.Offer("alpha", "a-image"))))
                .add(new ModelSpec("video-balanced", "Video B", Modality.VIDEO, Tier.BALANCED,
                        new PerSecondPricing(Money.ofDollars("0.20")),
                        List.of(new ModelSpec.Offer("alpha", "a-video"))));
        ledger = new BreakableLedger();
        service = new GenerationService(catalog, providers,
                new Accounts(ledger, System::currentTimeMillis));
        service.topUp(USER, Money.ofDollars("5.00"));
        Path web = temporary.newFolder("web").toPath();
        Path media = temporary.newFolder("media").toPath();
        Files.writeString(web.resolve("index.html"), "<h1>chat page</h1>");
        Files.writeString(media.resolve("clip.mp4"), "0123456789");
        Files.writeString(temporary.getRoot().toPath().resolve("secret.txt"), "keep out");
        server = new WebServer(service, USER, web, media, false, List.of(4, 6, 8));
        server.start(0);
    }

    /**
     * After every test: stop the server.
     */
    @After
    public void tearDown() {
        server.stop();
    }

    private HttpResponse<String> get(String path, String... headers)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(address(path)).GET();
        if (headers.length > 0) {
            request.headers(headers);
        }
        return browser.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String contentType, String body)
            throws IOException, InterruptedException {
        return browser.send(HttpRequest.newBuilder(address(path))
                        .header("Content-Type", contentType)
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private URI address(String path) {
        return URI.create("http://127.0.0.1:" + server.port() + path);
    }

    private static JsonObject json(HttpResponse<String> response) {
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    /**
     * The state tells the page everything it shows around the chat: the wallet, the rules, the
     * models with their prices, and whether real providers are behind the server.
     */
    @Test
    public void testTheStateDescribesWalletRulesAndModels()
            throws IOException, InterruptedException {
        HttpResponse<String> response = get("/api/state");

        assertEquals(OK, response.statusCode());
        JsonObject state = json(response);
        assertEquals(USER, state.get("user").getAsString());
        assertFalse(state.get("live").getAsBoolean());
        assertEquals("$5.00", state.get("balance").getAsString());
        assertEquals(5_000_000L, state.get("balanceMicros").getAsLong());
        assertEquals("$1.00", state.getAsJsonObject("policy").get("confirmAbove").getAsString());
        assertEquals(3, state.getAsJsonArray("models").size());
        assertEquals("$0.02 per image", state.getAsJsonArray("models").get(1).getAsJsonObject()
                .get("price").getAsString());
        assertEquals(1, state.getAsJsonArray("ledger").size());
    }

    /**
     * A top-up answers with the new state. An amount that is not a number is answered with 400
     * and changes nothing.
     */
    @Test
    public void testATopUpChangesTheBalance() throws IOException, InterruptedException {
        HttpResponse<String> good = post("/api/topup", JSON, "{\"amount\":\"2.50\"}");
        HttpResponse<String> bad = post("/api/topup", JSON, "{\"amount\":\"a lot\"}");

        assertEquals(OK, good.statusCode());
        assertEquals("$7.50", json(good).get("balance").getAsString());
        assertEquals(400, bad.statusCode());
        assertEquals("amount is not an amount in dollars: a lot",
                json(bad).get("error").getAsString());
        assertEquals(Money.ofDollars("7.50"), service.balanceOf(USER));
    }

    /**
     * A text request is answered as a stream of events: the words while they arrive, and at the
     * end exactly one result with the status, the cost and the new balance.
     */
    @Test
    public void testGenerateStreamsTheTextAndEndsWithOneResult()
            throws IOException, InterruptedException {
        HttpResponse<String> response = post("/api/generate", JSON,
                "{\"modality\":\"TEXT\",\"prompt\":\"hello world\"}");

        assertEquals(OK, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .startsWith("text/event-stream"));
        String[] events = response.body().split("\n\n");
        assertEquals("event: chunk\ndata: {\"text\":\"Echo \"}", events[0]);
        String last = events[events.length - 1];
        assertTrue(last.startsWith("event: result\ndata: "));
        JsonObject result = JsonParser.parseString(last.substring(last.indexOf('{')))
                .getAsJsonObject();
        assertEquals("COMPLETED", result.get("status").getAsString());
        assertEquals("text-balanced", result.get("model").getAsString());
        assertEquals("Text B", result.get("modelName").getAsString());
        assertEquals("alpha", result.get("provider").getAsString());
        assertEquals("Echo from a-text: hello world", result.get("output").getAsString());
        assertEquals(service.balanceOf(USER).micros(), result.get("balanceMicros").getAsLong());
        assertTrue(service.balanceOf(USER).micros() < 5_000_000L);
    }

    /**
     * An expensive video is not run at once. The quote says so in advance, the first try comes
     * back as NEEDS_CONFIRMATION with the price, and the confirmed try is run and charged.
     */
    @Test
    public void testAnExpensiveVideoWaitsForConfirmation()
            throws IOException, InterruptedException {
        String video = "\"modality\":\"VIDEO\",\"prompt\":\"a paper boat\",\"durationSeconds\":8";

        JsonObject quote = json(post("/api/quote", JSON, "{" + video + "}"));
        String first = post("/api/generate", JSON, "{" + video + "}").body();
        String second = post("/api/generate", JSON, "{" + video + ",\"confirmed\":true}").body();

        assertEquals("$1.60", quote.get("quote").getAsString());
        assertTrue(quote.get("needsConfirmation").getAsBoolean());
        assertTrue(first.contains("\"status\":\"NEEDS_CONFIRMATION\""));
        assertTrue(first.contains("\"cost\":\"$1.60\""));
        assertTrue(second.contains("\"status\":\"COMPLETED\""));
        assertEquals(Money.ofDollars("3.40"), service.balanceOf(USER));
    }

    /**
     * What the page sends is checked before anything runs. A wrong value is answered with 400
     * and a message; a body that is not JSON, or not sent as JSON, is not accepted either.
     */
    @Test
    public void testAWrongRequestIsAnsweredWithAnError()
            throws IOException, InterruptedException {
        HttpResponse<String> tooMany = post("/api/generate", JSON,
                "{\"modality\":\"IMAGE\",\"prompt\":\"a red bike\",\"imageCount\":9}");
        HttpResponse<String> wrongLength = post("/api/generate", JSON,
                "{\"modality\":\"VIDEO\",\"prompt\":\"a paper boat\",\"durationSeconds\":5}");
        HttpResponse<String> notJson = post("/api/generate", JSON, "hello");
        HttpResponse<String> form = post("/api/topup", "application/x-www-form-urlencoded",
                "amount=5");
        HttpResponse<String> wrongMethod = get("/api/topup");

        assertEquals(400, tooMany.statusCode());
        assertEquals("at most 4 images per request", json(tooMany).get("error").getAsString());
        assertEquals(400, wrongLength.statusCode());
        assertEquals("durationSeconds must be one of [4, 6, 8]",
                json(wrongLength).get("error").getAsString());
        assertEquals(400, notJson.statusCode());
        assertEquals(415, form.statusCode());
        assertEquals(405, wrongMethod.statusCode());
        assertEquals(Money.ofDollars("5.00"), service.balanceOf(USER));
    }

    /**
     * The page and the media are served as files. A video player asks for a part of a file
     * with a Range header and gets exactly that part. An address that tries to leave the folder
     * is answered with 404.
     */
    @Test
    public void testFilesAreServedOnlyFromInsideTheirFolder()
            throws IOException, InterruptedException {
        HttpResponse<String> page = get("/");
        HttpResponse<String> part = get("/media/clip.mp4", "Range", "bytes=2-5");
        HttpResponse<String> outside = get("/media/%2e%2e/secret.txt");
        HttpResponse<String> missing = get("/media/nothing.png");

        assertEquals(OK, page.statusCode());
        assertEquals("<h1>chat page</h1>", page.body());
        assertEquals(206, part.statusCode());
        assertEquals("2345", part.body());
        assertEquals("bytes 2-5/10", part.headers().firstValue("Content-Range").orElse(""));
        assertEquals("video/mp4", part.headers().firstValue("Content-Type").orElse(""));
        assertEquals(404, outside.statusCode());
        assertEquals(404, missing.statusCode());
    }

    /**
     * A failure on our side, here a ledger that cannot be written, is answered with status 500
     * and a message, and the money does not change.
     */
    @Test
    public void testAFailureOnOurSideIsAnsweredWith500()
            throws IOException, InterruptedException {
        ledger.breakDown();

        HttpResponse<String> response = post("/api/topup", JSON, "{\"amount\":\"1.00\"}");

        assertEquals(SERVER_ERROR, response.statusCode());
        assertTrue(json(response).has("error"));
        assertEquals(5_000_000L, json(get("/api/state")).get("balanceMicros").getAsLong());
    }

}
