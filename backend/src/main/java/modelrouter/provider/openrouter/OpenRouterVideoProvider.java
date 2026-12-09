/**
 * File Name: OpenRouterVideoProvider.java
 * Description: The provider that gets videos from real video models through OpenRouter.
 */

package modelrouter.provider.openrouter;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import modelrouter.core.GenerationListener;
import modelrouter.core.GenerationRequest;
import modelrouter.core.Usage;
import modelrouter.media.MediaStore;
import modelrouter.provider.ModelProvider;
import modelrouter.provider.ProviderException;
import modelrouter.provider.ProviderResult;

/**
 * Videos from a real video model, through OpenRouter's videos endpoint.
 * A video takes from half a minute to several minutes, so OpenRouter does not answer with the
 * video. It answers with a job: this class submits the job, asks again and again how far it is,
 * and fetches the file once it is finished.
 * Reference: OpenRouter documentation, "Videos",
 * https://openrouter.ai/docs/api_reference/videos.md (read on 12/08/2026).
 */
public final class OpenRouterVideoProvider implements ModelProvider {

    // Size and sound are fixed here, because the price in the catalog is the price of this choice.
    private static final String RESOLUTION = "720p";
    private static final String ASPECT_RATIO = "16:9";
    private static final Duration DEFAULT_POLL_INTERVAL = Duration.ofSeconds(10);
    private static final Duration DEFAULT_PATIENCE = Duration.ofMinutes(10);
    private static final int MAX_FAILED_POLLS = 5;
    private static final int DOWNLOAD_ATTEMPTS = 3;

    // The name of this provider, as it is written in the offers of the catalog.
    private final String id;
    private final OpenRouterClient client;
    private final MediaStore store;
    // How long to wait between two questions about the job.
    private final Duration pollInterval;
    // How long to keep asking before giving up.
    private final Duration patience;

    // The fields we read from a job. Everything else is ignored.
    private record Job(String status, String statusDetail, Double progress, String pollingUrl,
            List<String> unsignedUrls, JsonElement error) {}

    /**
     * Create the provider with the waiting times used for real jobs.
     *
     * @param id the name of this provider
     * @param client sends the requests to OpenRouter
     * @param store keeps the videos
     */
    public OpenRouterVideoProvider(String id, OpenRouterClient client, MediaStore store) {
        this(id, client, store, DEFAULT_POLL_INTERVAL, DEFAULT_PATIENCE);
    }

    /**
     * Create the provider with waiting times of your own. The tests use very short ones.
     *
     * @param id the name of this provider
     * @param client sends the requests to OpenRouter
     * @param store keeps the videos
     * @param pollInterval how long to wait between two questions about the job
     * @param patience how long to keep asking before giving up
     * @throws IllegalArgumentException if a value is missing
     */
    public OpenRouterVideoProvider(String id, OpenRouterClient client, MediaStore store,
            Duration pollInterval, Duration patience) {
        if (id == null || id.isBlank() || client == null || store == null
                || pollInterval == null || patience == null) {
            throw new IllegalArgumentException("all five values are required");
        }
        this.id = id;
        this.client = client;
        this.store = store;
        this.pollInterval = pollInterval;
        this.patience = patience;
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
     * Generate one video: submit the job, wait for it, fetch the file and keep it.
     *
     * @param upstreamModel OpenRouter's name for the model
     * @param request what the user asked for
     * @param listener is told how far the job is
     * @return the address of the video and its length in seconds
     * @throws ProviderException if the job cannot be submitted, fails, or takes too long
     */
    @Override
    public ProviderResult generate(String upstreamModel, GenerationRequest request,
            GenerationListener listener) throws ProviderException {
        Job submitted = client.postJson("/videos", body(upstreamModel, request), Job.class);
        if (submitted.pollingUrl() == null) {
            throw OpenRouterClient.fail("the answer has no address to ask for the job", true);
        }
        listener.onProgress("submitted");
        Job finished = waitFor(submitted.pollingUrl(), listener);
        listener.onProgress("downloading");
        byte[] video = download(finished);
        try {
            String address = store.save(video, "mp4");
            return new ProviderResult(address, Usage.ofSeconds(request.durationSeconds()));
        } catch (IOException e) {
            throw OpenRouterClient.fail("cannot keep the video: " + e.getMessage(), true);
        }
    }

    /**
     * Build the JSON OpenRouter expects for a video job.
     *
     * @param upstreamModel OpenRouter's name for the model
     * @param request what the user asked for
     * @return the request body
     */
    private static JsonObject body(String upstreamModel, GenerationRequest request) {
        JsonObject body = new JsonObject();
        body.addProperty("model", upstreamModel);
        body.addProperty("prompt", request.prompt());
        body.addProperty("duration", request.durationSeconds());
        body.addProperty("resolution", RESOLUTION);
        body.addProperty("aspect_ratio", ASPECT_RATIO);
        // Sound costs up to twice as much per second. The catalog price is the price without it.
        body.addProperty("generate_audio", false);
        return body;
    }

    /**
     * Ask about the job until it is finished.
     *
     * @param pollingUrl the address OpenRouter gave for asking about this job
     * @param listener is told whenever the job reaches a new step
     * @return the finished job, which carries the address of the video
     * @throws ProviderException if the job fails, or is not finished in time
     */
    private Job waitFor(String pollingUrl, GenerationListener listener) throws ProviderException {
        long deadline = System.nanoTime() + patience.toNanos();
        String lastReport = "";
        int failedPolls = 0;
        while (System.nanoTime() < deadline) {
            pause();
            Job job;
            try {
                job = client.getJson(pollingUrl, Job.class);
                failedPolls = 0;
            } catch (ProviderException e) {
                // One question that got no answer is not a failed video. Ask again, a few times.
                failedPolls++;
                if (failedPolls >= MAX_FAILED_POLLS) {
                    throw e;
                }
                continue;
            }
            String status = job.status() == null ? "" : job.status();
            if (status.equals("completed")) {
                return job;
            }
            if (status.equals("failed") || status.equals("cancelled") || status.equals("expired")) {
                throw failed(job, status);
            }
            String report = describe(job, status);
            if (!report.equals(lastReport)) {
                listener.onProgress(report);
                lastReport = report;
            }
        }
        throw OpenRouterClient.fail(
                "the video was not finished after " + patience.toMinutes() + " minutes", true);
    }

    /**
     * Describe where a running job is, for the progress line the user sees.
     *
     * @param job the job as OpenRouter just reported it
     * @param status its status
     * @return for example "queued at provider" or "generating 40%"
     */
    private static String describe(Job job, String status) {
        String step = job.statusDetail() == null ? status : job.statusDetail();
        step = step.replace('_', ' ');
        return job.progress() == null ? step : step + " " + Math.round(job.progress()) + "%";
    }

    /**
     * Build the exception for a job that ended without a video.
     * A video that the content check rejected would be rejected by any provider.
     *
     * @param job the job as OpenRouter reported it
     * @param status its final status
     * @return the exception to throw
     */
    private static ProviderException failed(Job job, String status) {
        String reason = status;
        if (job.error() != null && !job.error().isJsonNull()) {
            reason = job.error().isJsonPrimitive()
                    ? job.error().getAsString() : job.error().toString();
        }
        boolean refused = reason.toLowerCase(Locale.ROOT).contains("moderation");
        return OpenRouterClient.fail("the video job ended as " + status + ": " + reason, !refused);
    }

    /**
     * Fetch the finished video.
     * Right after a job is finished the file is sometimes not ready yet, so try a few times.
     *
     * @param job the finished job
     * @return the bytes of the video
     * @throws ProviderException if the job has no address, or the file cannot be fetched
     */
    private byte[] download(Job job) throws ProviderException {
        if (job.unsignedUrls() == null || job.unsignedUrls().isEmpty()) {
            throw OpenRouterClient.fail("the finished job has no address for the video", true);
        }
        ProviderException lastFailure = null;
        for (int attempt = 1; attempt <= DOWNLOAD_ATTEMPTS; attempt++) {
            try {
                return client.getBytes(job.unsignedUrls().get(0));
            } catch (ProviderException e) {
                lastFailure = e;
                pause();
            }
        }
        throw lastFailure;
    }

    /**
     * Wait for one poll interval.
     *
     * @throws ProviderException if the thread is interrupted while waiting
     */
    private void pause() throws ProviderException {
        try {
            Thread.sleep(pollInterval.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw OpenRouterClient.fail("interrupted while waiting for the video", true);
        }
    }

}
