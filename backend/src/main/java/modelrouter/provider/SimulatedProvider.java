/**
 * File Name: SimulatedProvider.java
 * Description: A provider that calls no outside service, for the tests and for the demo.
 */

package modelrouter.provider;

import modelrouter.core.GenerationListener;
import modelrouter.core.GenerationRequest;
import modelrouter.core.Modality;
import modelrouter.core.Usage;

/**
 * A provider that calls nobody.
 * It answers a text request by echoing the prompt word by word, and an image or video request with a made-up location.
 * A test can tell it to fail, the way a real provider sometimes does.
 */
public final class SimulatedProvider implements ModelProvider {

    // The name of this provider, as it is written in the offers of the catalog. Never changes.
    private final String id;
    // How many of the next calls must fail like an outage. Counts down to zero.
    private int failuresLeft;
    // True when the next call must fail like a content refusal. Goes back to false after one call.
    private boolean refuseNext;
    // How many times generate was called so far, failed calls included.
    private int callCount;

    /**
     * Create a simulated provider.
     *
     * @param id the name of this provider, as it is written in the offers of the catalog
     * @throws IllegalArgumentException if the id is missing or blank
     */
    public SimulatedProvider(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id is required");
        }
        this.id = id;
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
     * Make the next calls fail the way an outage would: another provider may still succeed.
     *
     * @param count how many calls fail before this provider works again
     * @throws IllegalArgumentException if the count is negative
     */
    public synchronized void failNextCalls(int count) {
        if (count < 0) {
            throw new IllegalArgumentException("count cannot be negative");
        }
        failuresLeft = count;
    }

    /**
     * Make the next call fail the way a content refusal would: no provider would accept it.
     */
    public synchronized void refuseNextCall() {
        refuseNext = true;
    }

    /**
     * Tell how many times this provider was called, failed calls included.
     *
     * @return the number of calls so far
     */
    public synchronized int callCount() {
        return callCount;
    }

    /**
     * Answer one request, or fail if a test asked for a failure.
     *
     * @param upstreamModel the name this provider uses for the model
     * @param request what the user asked for
     * @param listener receives the words of a text answer, and the progress of a video
     * @return the output and the usage
     * @throws ProviderException if this call was told to fail
     */
    @Override
    public synchronized ProviderResult generate(String upstreamModel, GenerationRequest request, GenerationListener listener) throws ProviderException {
        callCount++;
        if (failuresLeft > 0) {
            failuresLeft--;
            throw new ProviderException(id + " is unavailable (simulated)", true);
        }
        if (refuseNext) {
            refuseNext = false;
            throw new ProviderException(id + " refused the content (simulated)", false);
        }
        if (request.modality() == Modality.TEXT) {
            return echo(upstreamModel, request, listener);
        }
        if (request.modality() == Modality.IMAGE) {
            return new ProviderResult("simulated://image/" + request.requestId(), Usage.ofImages(request.imageCount()));
        }
        listener.onProgress("queued");
        listener.onProgress("rendering");
        return new ProviderResult("simulated://video/" + request.requestId(), Usage.ofSeconds(request.durationSeconds()));
    }

    /**
     * Answer a text request: hand the words to the listener one by one, then return them all.
     *
     * @param upstreamModel the name this provider uses for the model
     * @param request the text request
     * @param listener receives every word as soon as it is written
     * @return the whole answer and the tokens it used
     */
    private static ProviderResult echo(String upstreamModel, GenerationRequest request, GenerationListener listener) {
        String[] words = ("Echo from " + upstreamModel + ": " + request.prompt()).split(" ");
        for (String word : words) {
            listener.onChunk(word + " ");
        }
        long inputTokens = request.inputChars() / 4;
        return new ProviderResult(String.join(" ", words), Usage.ofTokens(inputTokens, words.length));
    }

}












