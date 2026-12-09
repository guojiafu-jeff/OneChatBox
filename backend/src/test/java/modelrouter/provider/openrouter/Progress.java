/**
 * File Name: Progress.java
 * Description: A listener for the tests that collects the progress messages of a request.
 */

package modelrouter.provider.openrouter;

import java.util.ArrayList;
import java.util.List;
import modelrouter.core.GenerationListener;

/**
 * Collects progress messages, so a test can check which steps were reported.
 * A lambda cannot do this: it can only stand for onChunk, the one method without a body.
 */
final class Progress implements GenerationListener {

    private final List<String> messages = new ArrayList<>();

    @Override
    public void onChunk(String text) {
        // Pictures and videos have no text.
    }

    @Override
    public void onProgress(String message) {
        messages.add(message);
    }

    /**
     * Give the messages received so far, oldest first.
     *
     * @return a copy of the list
     */
    List<String> messages() {
        return List.copyOf(messages);
    }

}
