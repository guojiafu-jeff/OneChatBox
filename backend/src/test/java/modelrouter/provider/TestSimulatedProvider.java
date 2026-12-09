/**
 * File Name: TestSimulatedProvider.java
 * Description: Unit tests of SimulatedProvider: its answers, and the failures a test can order.
 */

package modelrouter.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import modelrouter.core.GenerationListener;
import modelrouter.core.GenerationRequest;
import modelrouter.core.Modality;
import modelrouter.core.Usage;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests of the simulated provider: what it answers, and how it fails when a test tells it to.
 */
public class TestSimulatedProvider {

    private static final String USER = "jeff";

    private SimulatedProvider alpha;
    private List<String> chunks;

    /**
     * Before every test: a provider called alpha, and an empty list that collects the text the provider hands over.
     */
    @Before
    public void setUp() {
        alpha = new SimulatedProvider("alpha");
        chunks = new ArrayList<>();
    }

    /**
     * Create a text request with the prompt "hello world".
     *
     * @return a new request; every call gives a request with an id of its own
     */
    private static GenerationRequest textRequest() {
        return GenerationRequest.builder(USER, Modality.TEXT, "hello world").build();
    }

    /**
     * A text answer reaches the listener word by word while the call is running (Callback
     * pattern). The result holds the whole answer and the tokens it used.
     */
    @Test
    public void testTextIsHandedOverWordByWord() throws ProviderException {
        ProviderResult result = alpha.generate("a-text", textRequest(), chunks::add);

        assertEquals(List.of("Echo ", "from ", "a-text: ", "hello ", "world "), chunks);
        assertEquals("Echo from a-text: hello world", result.output());
        assertEquals(Usage.ofTokens(2, 5), result.usage());
        assertEquals(1, alpha.callCount());
    }

    /**
     * An image request and a video request get a made-up location and the usage that was asked for.
     * A video also reports its progress to the listener.
     */
    @Test
    public void testImageAndVideoGiveALocationAndTheUsage() throws ProviderException {
        GenerationRequest image = GenerationRequest.builder(USER, Modality.IMAGE, "a red bike")
                .imageCount(2).build();
        GenerationRequest video = GenerationRequest.builder(USER, Modality.VIDEO, "a red bike")
                .durationSeconds(8).build();
        List<String> progress = new ArrayList<>();
        GenerationListener listener = new GenerationListener() {
            @Override
            public void onChunk(String text) {
                chunks.add(text);
            }

            @Override
            public void onProgress(String message) {
                progress.add(message);
            }
        };

        ProviderResult picture = alpha.generate("a-image", image, listener);
        ProviderResult clip = alpha.generate("a-video", video, listener);

        assertEquals("simulated://image/" + image.requestId(), picture.output());
        assertEquals(Usage.ofImages(2), picture.usage());
        assertEquals("simulated://video/" + video.requestId(), clip.output());
        assertEquals(Usage.ofSeconds(8), clip.usage());
        assertEquals(List.of("queued", "rendering"), progress);
        assertTrue(chunks.isEmpty());
    }

    /**
     * Product rule 9 needs a provider that is down.
     * After failNextCalls(2), two calls fail with an exception that says "another provider may succeed", and the third call works.
     */
    @Test
    public void testFailsLikeAnOutageAsOftenAsItWasTold() throws ProviderException {
        alpha.failNextCalls(2);

        for (int i = 0; i < 2; i++) {
            ProviderException outage = assertThrows(ProviderException.class,
                    () -> alpha.generate("a-text", textRequest(), chunks::add));
            assertTrue(outage.isRetryable());
            assertEquals("alpha is unavailable (simulated)", outage.getMessage());
        }
        assertTrue(chunks.isEmpty());

        alpha.generate("a-text", textRequest(), chunks::add);

        assertEquals(5, chunks.size());
        assertEquals(3, alpha.callCount());
    }

    /**
     * Product rule 11 needs a provider that refuses the content.
     * After refuseNextCall(), one call fails with an exception that says "no provider would accept this", and the call after it works.
     */
    @Test
    public void testRefusesOneCallLikeAContentRefusal() throws ProviderException {
        alpha.refuseNextCall();

        ProviderException refusal = assertThrows(ProviderException.class,
                () -> alpha.generate("a-text", textRequest(), chunks::add));
        assertFalse(refusal.isRetryable());

        alpha.generate("a-text", textRequest(), chunks::add);

        assertEquals(2, alpha.callCount());
    }

    /**
     * Values that make no sense are rejected.
     */
    @Test
    public void testRejectsInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> new SimulatedProvider(" "));
        assertThrows(IllegalArgumentException.class, () -> alpha.failNextCalls(-1));
        assertThrows(IllegalArgumentException.class,
                () -> new ProviderResult(null, Usage.ofImages(1)));
        assertThrows(IllegalArgumentException.class,
                () -> new ProviderResult("simulated://image/1", null));
    }

}
