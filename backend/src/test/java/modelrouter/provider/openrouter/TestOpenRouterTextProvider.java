/**
 * File Name: TestOpenRouterTextProvider.java
 * Description: Tests of the text provider against a fake OpenRouter that answers like the real one.
 */

package modelrouter.provider.openrouter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import modelrouter.core.GenerationRequest;
import modelrouter.core.Modality;
import modelrouter.core.Usage;
import modelrouter.provider.ProviderException;
import modelrouter.provider.ProviderResult;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests of OpenRouterTextProvider.
 * The provider talks to a FakeOpenRouter on this computer, which answers in the format of
 * OpenRouter's documentation. No test reaches the real service.
 */
public class TestOpenRouterTextProvider {

    private static final String USER = "jeff";
    private static final int OK = 200;

    private FakeOpenRouter openRouter;
    private OpenRouterTextProvider provider;
    private List<String> chunks;

    /**
     * Before every test: a fake OpenRouter, a provider that talks to it, and an empty list that
     * collects the text the provider hands over.
     *
     * @throws IOException if the fake server cannot start
     */
    @Before
    public void setUp() throws IOException {
        openRouter = new FakeOpenRouter();
        provider = new OpenRouterTextProvider("openrouter-text", openRouter.client());
        chunks = new ArrayList<>();
    }

    /**
     * After every test: stop the fake server.
     */
    @After
    public void tearDown() {
        openRouter.stop();
    }

    /**
     * A streamed answer reaches the listener piece by piece, and the token counts of the last
     * piece become the usage. Comment lines and pieces without text are passed over.
     * The request that was sent carries the key, the upstream model, the history and the limit.
     */
    @Test
    public void testStreamedTextReachesTheListenerPieceByPiece() throws ProviderException {
        openRouter.willAnswer(OK, ": OPENROUTER PROCESSING\n\n"
                + "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":\"\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":null,\"reasoning\":\"hm\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"Hel\"}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"lo\"}}]}\n\n"
                + "data: {\"choices\":[],"
                + "\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":5}}\n\n"
                + "data: [DONE]\n\n");
        GenerationRequest request = GenerationRequest.builder(USER, Modality.TEXT, "and now?")
                .addTurn(true, "hi").addTurn(false, "hello").build();

        ProviderResult result = provider.generate("openai/gpt-6-luna", request, chunks::add);

        assertEquals(List.of("Hel", "lo"), chunks);
        assertEquals("Hello", result.output());
        assertEquals(Usage.ofTokens(12, 5), result.usage());
        FakeOpenRouter.Call call = openRouter.calls().get(0);
        assertEquals("POST", call.method());
        assertEquals("/api/v1/chat/completions", call.path());
        assertEquals("Bearer " + FakeOpenRouter.KEY, call.authorization());
        JsonObject sent = JsonParser.parseString(call.body()).getAsJsonObject();
        assertEquals("openai/gpt-6-luna", sent.get("model").getAsString());
        assertTrue(sent.get("stream").getAsBoolean());
        assertEquals(request.maxOutputTokens(), sent.get("max_tokens").getAsInt());
        assertEquals(3, sent.getAsJsonArray("messages").size());
        assertEquals("assistant", sent.getAsJsonArray("messages").get(1).getAsJsonObject()
                .get("role").getAsString());
    }

    /**
     * An error can arrive in the middle of an answer, while the HTTP status is still 200.
     * The provider reports it as a failure another provider may repair; the text that had
     * already arrived was handed over before.
     */
    @Test
    public void testAnErrorInTheMiddleOfTheAnswerIsAFailure() {
        openRouter.willAnswer(OK, "data: {\"choices\":[{\"delta\":{\"content\":\"Hel\"}}]}\n\n"
                + "data: {\"error\":{\"code\":502,\"message\":\"Provider disconnected\"},"
                + "\"choices\":[{\"delta\":{\"content\":\"\"},\"finish_reason\":\"error\"}]}\n\n");
        GenerationRequest request = GenerationRequest.builder(USER, Modality.TEXT, "hi").build();

        ProviderException failure = assertThrows(ProviderException.class,
                () -> provider.generate("openai/gpt-6-luna", request, chunks::add));

        assertTrue(failure.isRetryable());
        assertEquals(List.of("Hel"), chunks);
    }

    /**
     * The HTTP status decides what kind of failure it is.
     * 400 means the request itself is wrong, so no other provider is tried; 402 (no credits) is
     * a problem on the provider's side, so another provider may try.
     */
    @Test
    public void testTheStatusDecidesWhetherAnotherProviderMayTry() {
        openRouter.willAnswer(400, "{\"error\":{\"code\":400,\"message\":\"bad parameter\"}}");
        openRouter.willAnswer(402, "{\"error\":{\"code\":402,\"message\":\"no credits\"}}");
        GenerationRequest request = GenerationRequest.builder(USER, Modality.TEXT, "hi").build();

        ProviderException badRequest = assertThrows(ProviderException.class,
                () -> provider.generate("openai/gpt-6-luna", request, chunks::add));
        ProviderException noCredits = assertThrows(ProviderException.class,
                () -> provider.generate("openai/gpt-6-luna", request, chunks::add));

        assertFalse(badRequest.isRetryable());
        assertEquals("HTTP 400: bad parameter", badRequest.getMessage());
        assertTrue(noCredits.isRetryable());
        assertTrue(chunks.isEmpty());
    }

}