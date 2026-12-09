/**
 * File Name: TestGenerationRequest.java
 * Description: Unit tests of GenerationRequest and its Builder: defaults, options and checks.
 */

package modelrouter.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Optional;
import org.junit.Test;

/**
 * Tests of the request and of the Builder that creates it.
 */
public class TestGenerationRequest {

    private static final String USER = "jeff";

    /**
     * A request built from the three required values alone gets a default for every number.
     */
    @Test
    public void testUnsetOptionsGetDefaults() {
        GenerationRequest text =
                GenerationRequest.builder(USER, Modality.TEXT, "Explain the Builder pattern").build();

        assertEquals(USER, text.userId());
        assertEquals(Modality.TEXT, text.modality());
        assertEquals("Explain the Builder pattern", text.prompt());
        assertEquals(1024, text.maxOutputTokens());
        assertTrue(text.history().isEmpty());
        assertFalse(text.confirmed());

        GenerationRequest image =
                GenerationRequest.builder(USER, Modality.IMAGE, "a red bicycle").build();
        assertEquals(1, image.imageCount());

        GenerationRequest video =
                GenerationRequest.builder(USER, Modality.VIDEO, "a cat surfing").build();
        assertEquals(5, video.durationSeconds());
    }

    /**
     * The tier and the model stay empty when the user picks neither.
     * The request records what the user chose; the default tier is applied later, by the catalog.
     */
    @Test
    public void testTierAndModelAreEmptyUnlessTheUserPicksThem() {
        GenerationRequest request = GenerationRequest.builder(USER, Modality.TEXT, "hello").build();

        assertEquals(Optional.empty(), request.tier());
        assertEquals(Optional.empty(), request.modelId());
    }

    /**
     * Options that were set are kept, and the calls that set them can be chained.
     */
    @Test
    public void testKeepsTheOptionsThatWereSet() {
        GenerationRequest request = GenerationRequest.builder(USER, Modality.VIDEO, "a cat surfing")
                .tier(Tier.BEST)
                .model("video-best")
                .durationSeconds(8)
                .confirmed(true)
                .build();

        assertEquals(Optional.of(Tier.BEST), request.tier());
        assertEquals(Optional.of("video-best"), request.modelId());
        assertEquals(8, request.durationSeconds());
        assertTrue(request.confirmed());
    }

    /**
     * build() refuses an option that does not belong to the modality of the request.
     */
    @Test
    public void testRejectsAnOptionOfAnotherModality() {
        assertThrows(IllegalArgumentException.class,
                () -> GenerationRequest.builder(USER, Modality.TEXT, "hello")
                        .durationSeconds(5)
                        .build());
        assertThrows(IllegalArgumentException.class,
                () -> GenerationRequest.builder(USER, Modality.IMAGE, "a red bicycle")
                        .maxOutputTokens(100)
                        .build());
        assertThrows(IllegalArgumentException.class,
                () -> GenerationRequest.builder(USER, Modality.VIDEO, "a cat surfing")
                        .addTurn(true, "an earlier message")
                        .build());
    }

    /**
     * build() refuses a blank prompt, a blank user and a number that is not larger than zero.
     */
    @Test
    public void testRejectsMissingOrImpossibleValues() {
        assertThrows(IllegalArgumentException.class,
                () -> GenerationRequest.builder(USER, Modality.TEXT, "   ").build());
        assertThrows(IllegalArgumentException.class,
                () -> GenerationRequest.builder("", Modality.TEXT, "hello").build());
        assertThrows(IllegalArgumentException.class,
                () -> GenerationRequest.builder(USER, Modality.IMAGE, "a red bicycle")
                        .imageCount(0)
                        .build());
    }

    /**
     * The history is sent to the model together with the prompt, so inputChars() counts both.
     * The list that a request hands out cannot be modified.
     */
    @Test
    public void testHistoryIsCountedAndCannotBeChanged() {
        GenerationRequest request = GenerationRequest.builder(USER, Modality.TEXT, "And you?")
                .addTurn(true, "Hello")
                .addTurn(false, "Hi, how are you?")
                .build();

        assertEquals(2, request.history().size());
        assertEquals(8 + 5 + 16, request.inputChars());
        assertThrows(UnsupportedOperationException.class,
                () -> request.history().add(new GenerationRequest.Turn(true, "one more")));
    }

    /**
     * Two requests never share an identifier, even if everything else about them is the same.
     */
    @Test
    public void testEveryRequestGetsItsOwnId() {
        GenerationRequest first = GenerationRequest.builder(USER, Modality.TEXT, "hello").build();
        GenerationRequest second = GenerationRequest.builder(USER, Modality.TEXT, "hello").build();

        assertNotEquals(first.requestId(), second.requestId());
    }
}


