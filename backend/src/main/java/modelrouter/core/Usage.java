/**
 * File Name: Usage.java
 * Description: The quantities a provider reports it used for one request.
 */

package modelrouter.core;

/**
 * What a provider reports it actually used for one request.
 * The price is worked out from these numbers after the request has finished.
 * A request of one modality fills only its own fields and leaves the others at zero.
 *
 * @param inputTokens tokens read by a text model
 * @param outputTokens tokens written by a text model
 * @param images pictures produced by an image model
 * @param seconds seconds of video produced by a video model
 */
public record Usage(long inputTokens, long outputTokens, int images, int seconds) {

    /**
     * Create the usage of a text request.
     *
     * @param inputTokens tokens read by the model
     * @param outputTokens tokens written by the model
     * @return a usage with only the two token fields filled
     */
    public static Usage ofTokens(long inputTokens, long outputTokens) {
        return new Usage(inputTokens, outputTokens, 0, 0);
    }

    /**
     * Create the usage of an image request.
     *
     * @param images how many pictures were produced
     * @return a usage with only the image field filled
     */
    public static Usage ofImages(int images) {
        return new Usage(0, 0, images, 0);
    }

    /**
     * Create the usage of a video request.
     *
     * @param seconds how many seconds of video were produced
     * @return a usage with only the seconds field filled
     */
    public static Usage ofSeconds(int seconds) {
        return new Usage(0, 0, 0, seconds);
    }

}













