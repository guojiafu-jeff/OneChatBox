/**
 * File Name: TestOpenRouterVideoProvider.java
 * Description: Tests of the video provider against a fake OpenRouter.
 */

package modelrouter.provider.openrouter;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import modelrouter.core.GenerationRequest;
import modelrouter.core.Modality;
import modelrouter.core.Usage;
import modelrouter.media.MediaStore;
import modelrouter.provider.ProviderException;
import modelrouter.provider.ProviderResult;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Tests of OpenRouterVideoProvider.
 * A real video takes minutes. The provider of these tests waits only a few milliseconds between
 * two questions, so every test is over at once.
 */
public class TestOpenRouterVideoProvider {

    private static final String USER = "jeff";
    private static final int OK = 200;
    private static final int ACCEPTED = 202;
    private static final Duration SHORT_WAIT = Duration.ofMillis(5);
    private static final Duration PATIENCE = Duration.ofSeconds(5);

    /** A folder of its own for every test. */
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private FakeOpenRouter openRouter;
    private Path folder;
    private OpenRouterVideoProvider provider;
    private Progress progress;
    private GenerationRequest request;

    /**
     * Before every test: a fake OpenRouter, an empty media folder, a provider that asks every
     * five milliseconds, and a request for a video of four seconds.
     *
     * @throws IOException if the fake server or the folder cannot be created
     */
    @Before
    public void setUp() throws IOException {
        openRouter = new FakeOpenRouter();
        folder = temporary.newFolder("media").toPath();
        provider = new OpenRouterVideoProvider("openrouter-video", openRouter.client(),
                new MediaStore(folder), SHORT_WAIT, PATIENCE);
        progress = new Progress();
        request = GenerationRequest.builder(USER, Modality.VIDEO, "a paper boat")
                .durationSeconds(4).build();
    }

    /**
     * After every test: stop the fake server.
     */
    @After
    public void tearDown() {
        openRouter.stop();
    }

    /**
     * The whole life of a video job: submit, ask twice, download.
     * The first download attempt is answered with 409 (not ready yet), which the provider
     * survives. The file ends up in the media folder and the usage is the length that was asked.
     */
    @Test
    public void testAJobIsSubmittedWatchedAndDownloaded() throws ProviderException, IOException {
        String job = openRouter.baseUrl() + "/videos/job-1";
        byte[] video = "these bytes stand for a video".getBytes(StandardCharsets.UTF_8);
        openRouter.willAnswer(ACCEPTED, "{\"id\":\"job-1\",\"polling_url\":\"" + job
                + "\",\"status\":\"pending\"}");
        openRouter.willAnswer(OK, "{\"status\":\"in_progress\",\"status_detail\":\"generating\","
                + "\"progress\":40}");
        openRouter.willAnswer(OK, "{\"status\":\"completed\",\"unsigned_urls\":[\"" + job
                + "/content?index=0\"]}");
        openRouter.willAnswer(409, "{\"error\":{\"code\":409,\"message\":\"not ready yet\"}}");
        openRouter.willAnswer(OK, video);

        ProviderResult result = provider.generate("google/veo-3.1-lite", request, progress);

        assertTrue(result.output().startsWith(MediaStore.ADDRESS_PREFIX));
        assertTrue(result.output().endsWith(".mp4"));
        assertArrayEquals(video, Files.readAllBytes(folder.resolve(
                result.output().substring(MediaStore.ADDRESS_PREFIX.length()))));
        assertEquals(Usage.ofSeconds(4), result.usage());
        assertEquals(List.of("submitted", "generating 40%", "downloading"), progress.messages());
        List<FakeOpenRouter.Call> calls = openRouter.calls();
        assertEquals(5, calls.size());
        assertEquals("POST", calls.get(0).method());
        assertEquals("/api/v1/videos", calls.get(0).path());
        assertTrue(calls.get(0).body().contains("\"duration\":4"));
        assertEquals("/api/v1/videos/job-1", calls.get(1).path());
        assertEquals("/api/v1/videos/job-1/content?index=0", calls.get(4).path());
    }

    /**
     * A video that the content check rejected would be rejected everywhere, so the failure is
     * of the kind that stops the chain from trying another provider.
     */
    @Test
    public void testARejectedVideoIsNotTriedElsewhere() {
        openRouter.willAnswer(ACCEPTED, "{\"id\":\"job-2\",\"polling_url\":\""
                + openRouter.baseUrl() + "/videos/job-2\",\"status\":\"pending\"}");
        openRouter.willAnswer(OK, "{\"status\":\"failed\","
                + "\"error\":\"Generated video rejected by content moderation.\"}");

        ProviderException failure = assertThrows(ProviderException.class,
                () -> provider.generate("google/veo-3.1-lite", request, progress));

        assertFalse(failure.isRetryable());
        assertEquals(List.of("submitted"), progress.messages());
    }

    /**
     * The API key is only sent to OpenRouter's own address.
     * Here the answer names an address on another server for the job. The provider refuses to
     * ask there, and the other server never receives a call.
     */
    @Test
    public void testTheKeyIsNeverSentToAnotherAddress() throws IOException {
        FakeOpenRouter stranger = new FakeOpenRouter();
        try {
            openRouter.willAnswer(ACCEPTED, "{\"id\":\"job-3\",\"polling_url\":\""
                    + stranger.baseUrl() + "/videos/job-3\",\"status\":\"pending\"}");

            ProviderException failure = assertThrows(ProviderException.class,
                    () -> provider.generate("google/veo-3.1-lite", request, progress));

            assertTrue(failure.getMessage().startsWith("refusing to send the API key"));
            assertTrue(stranger.calls().isEmpty());
            assertEquals(1, openRouter.calls().size());
        } finally {
            stranger.stop();
        }
    }

}
