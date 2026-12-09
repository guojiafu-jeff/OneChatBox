/**
 * File Name: OpenRouterImageProvider.java
 * Description: The provider that gets pictures from real image models through OpenRouter.
 */

package modelrouter.provider.openrouter;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import modelrouter.core.GenerationListener;
import modelrouter.core.GenerationRequest;
import modelrouter.core.Usage;
import modelrouter.media.MediaStore;
import modelrouter.provider.ModelProvider;
import modelrouter.provider.ProviderException;
import modelrouter.provider.ProviderResult;

/**
 * Pictures from a real image model, through OpenRouter's images endpoint.
 * OpenRouter answers with the bytes of the picture. They are kept in the media store, and the
 * result carries only the address of the file.
 * Reference: OpenRouter documentation, "Image generation",
 * https://openrouter.ai/docs/guides/overview/multimodal/image-generation.md (read on 12/08/2026).
 */
public final class OpenRouterImageProvider implements ModelProvider {

    // The size is fixed here, because the price in the catalog is the price of this size.
    private static final String RESOLUTION = "1K";

    // The name of this provider, as it is written in the offers of the catalog.
    private final String id;
    private final OpenRouterClient client;
    private final MediaStore store;

    // The fields we read from the answer. Everything else is ignored.
    private record Answer(List<Picture> data) {}

    private record Picture(String b64Json, String mediaType) {}

    /**
     * Create the provider.
     *
     * @param id the name of this provider
     * @param client sends the requests to OpenRouter
     * @param store keeps the pictures
     * @throws IllegalArgumentException if a value is missing
     */
    public OpenRouterImageProvider(String id, OpenRouterClient client, MediaStore store) {
        if (id == null || id.isBlank() || client == null || store == null) {
            throw new IllegalArgumentException("an id, a client and a store are required");
        }
        this.id = id;
        this.client = client;
        this.store = store;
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
     * Generate the pictures of one request, one call per picture.
     * Many image models only make one picture per call, so asking one at a time works for all.
     *
     * @param upstreamModel OpenRouter's name for the model
     * @param request what the user asked for
     * @param listener is told after every picture
     * @return the addresses of the pictures, one per line, and how many were made
     * @throws ProviderException if a call fails or a picture cannot be kept
     */
    @Override
    public ProviderResult generate(String upstreamModel, GenerationRequest request,
            GenerationListener listener) throws ProviderException {
        List<String> addresses = new ArrayList<>();
        for (int number = 1; number <= request.imageCount(); number++) {
            Answer answer = client.postJson("/images", body(upstreamModel, request), Answer.class);
            addresses.add(keep(answer));
            listener.onProgress("image " + number + " of " + request.imageCount() + " ready");
        }
        return new ProviderResult(String.join("\n", addresses), Usage.ofImages(addresses.size()));
    }

    /**
     * Build the JSON OpenRouter expects for one picture.
     *
     * @param upstreamModel OpenRouter's name for the model
     * @param request what the user asked for
     * @return the request body
     */
    private static JsonObject body(String upstreamModel, GenerationRequest request) {
        JsonObject body = new JsonObject();
        body.addProperty("model", upstreamModel);
        body.addProperty("prompt", request.prompt());
        body.addProperty("n", 1);
        body.addProperty("resolution", RESOLUTION);
        // Ask for the bytes themselves. The other choice is a link that stops working after a day.
        body.addProperty("response_format", "b64_json");
        return body;
    }

    /**
     * Take the picture out of an answer and keep it in the store.
     *
     * @param answer what OpenRouter sent
     * @return the address of the kept file
     * @throws ProviderException if the answer has no picture or the file cannot be written
     */
    private String keep(Answer answer) throws ProviderException {
        if (answer.data() == null || answer.data().isEmpty()
                || answer.data().get(0).b64Json() == null) {
            throw OpenRouterClient.fail("the answer has no picture in it", true);
        }
        Picture picture = answer.data().get(0);
        try {
            byte[] bytes = Base64.getDecoder().decode(picture.b64Json());
            return store.save(bytes, extensionOf(picture.mediaType()));
        } catch (IllegalArgumentException e) {
            throw OpenRouterClient.fail("the picture in the answer cannot be decoded", true);
        } catch (IOException e) {
            throw OpenRouterClient.fail("cannot keep the picture: " + e.getMessage(), true);
        }
    }

    /**
     * Choose the file extension for a media type such as image/png.
     *
     * @param mediaType the media type OpenRouter reported, or null
     * @return the extension without a dot
     */
    private static String extensionOf(String mediaType) {
        if ("image/jpeg".equals(mediaType)) {
            return "jpg";
        }
        if ("image/webp".equals(mediaType)) {
            return "webp";
        }
        return "png";
    }

}
