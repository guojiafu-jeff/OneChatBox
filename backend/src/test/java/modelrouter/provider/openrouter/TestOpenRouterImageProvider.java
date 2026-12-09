/**
 * File Name: TestOpenRouterImageProvider.java
 * Description: Tests of the image provider against a fake OpenRouter.
 */

package modelrouter.provider.openrouter;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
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
 * Tests of OpenRouterImageProvider.
 * The pictures are written to a temporary folder that JUnit removes after every test.
 */
public class TestOpenRouterImageProvider {

    private static final String USER = "jeff";
    private static final int OK = 200;

    /** A folder of its own for every test. */
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private FakeOpenRouter openRouter;
    private Path folder;
    private OpenRouterImageProvider provider;
    private Progress progress;

    /**
     * Before every test: a fake OpenRouter, an empty media folder and a provider that uses both.
     *
     * @throws IOException if the fake server or the folder cannot be created
     */
    @Before
    public void setUp() throws IOException {
        openRouter = new FakeOpenRouter();
        folder = temporary.newFolder("media").toPath();
        provider = new OpenRouterImageProvider("openrouter-image", openRouter.client(),
                new MediaStore(folder));
        progress = new Progress();
    }

    /**
     * After every test: stop the fake server.
     */
    @After
    public void tearDown() {
        openRouter.stop();
    }

    /**
     * Describe a picture the way OpenRouter's answer does.
     *
     * @param content the bytes of the picture
     * @return the JSON of the answer
     */
    private static String answerWith(byte[] content) {
        return "{\"data\":[{\"b64_json\":\"" + Base64.getEncoder().encodeToString(content)
                + "\",\"media_type\":\"image/png\"}]}";
    }

    /**
     * Two pictures are asked for one at a time. Each one is kept as a file, the result carries
     * the two addresses, one per line, and the usage counts two pictures.
     */
    @Test
    public void testEveryPictureIsKeptAndTheResultCarriesTheAddresses()
            throws ProviderException, IOException {
        byte[] first = "first picture".getBytes(StandardCharsets.UTF_8);
        byte[] second = "second picture".getBytes(StandardCharsets.UTF_8);
        openRouter.willAnswer(OK, answerWith(first));
        openRouter.willAnswer(OK, answerWith(second));
        GenerationRequest request = GenerationRequest.builder(USER, Modality.IMAGE, "a red bike")
                .imageCount(2).build();

        ProviderResult result = provider.generate("black-forest-labs/flux-3-image", request,
                progress);

        String[] addresses = result.output().split("\n");
        assertEquals(2, addresses.length);
        assertTrue(addresses[0].startsWith(MediaStore.ADDRESS_PREFIX));
        assertTrue(addresses[0].endsWith(".png"));
        assertArrayEquals(first, Files.readAllBytes(fileOf(addresses[0])));
        assertArrayEquals(second, Files.readAllBytes(fileOf(addresses[1])));
        assertEquals(Usage.ofImages(2), result.usage());
        assertEquals(List.of("image 1 of 2 ready", "image 2 of 2 ready"), progress.messages());
        assertEquals(2, openRouter.calls().size());
        assertEquals("/api/v1/images", openRouter.calls().get(0).path());
        assertEquals(1, JsonParser.parseString(openRouter.calls().get(0).body())
                .getAsJsonObject().get("n").getAsInt());
    }

    /**
     * An answer without a picture is a failure, and nothing is written to the folder.
     */
    @Test
    public void testAnAnswerWithoutAPictureIsAFailure() throws IOException {
        openRouter.willAnswer(OK, "{\"data\":[]}");
        GenerationRequest request =
                GenerationRequest.builder(USER, Modality.IMAGE, "a red bike").build();

        ProviderException failure = assertThrows(ProviderException.class,
                () -> provider.generate("black-forest-labs/flux-3-image", request,
                        progress));

        assertTrue(failure.isRetryable());
        try (var files = Files.list(folder)) {
            assertEquals(0, files.count());
        }
    }

    private Path fileOf(String address) {
        return folder.resolve(address.substring(MediaStore.ADDRESS_PREFIX.length()));
    }

}
