/**
 * File Name: GenerationListener.java
 * Description: Callback through which a running request hands over partial output and progress.
 */

package modelrouter.core;

/**
 * Callback of a running request (Callback pattern).
 * The caller passes an object of this type along with a request.
 * While the request is running, the provider calls it back to hand over text as soon as it exists and to report progress.
 * The provider does not know who is listening: a test collects the pieces in a list, a web server would push them to the browser.
 */
@FunctionalInterface
public interface GenerationListener {

    /**
     * Receive the next piece of generated text.
     *
     * @param text the piece that was just produced
     */
    void onChunk(String text);

    /**
     * Receive a progress message of a long job, such as a video being rendered.
     * Does nothing unless a listener overrides it.
     *
     * @param message a short description of the stage the job has reached
     */
    default void onProgress(String message) {
        // Ignored by default.
    }

}
