/**
 * File Name: GenerationRequest.java
 * Description: One generation request and the Builder that creates it (Builder pattern).
 */

package modelrouter.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Everything the application needs to know about one thing a user asks for.
 * Builder pattern: this class is the Product.
 * Its constructor is private, so the only way to get a request is {@link #builder} followed by {@link Builder#build}。
 * build() refuses a request whose options do not fit together.
 * A request never changes after it is built.
 */
public final class GenerationRequest {

    /**
     *  One earlier message of the conversation, sent along so that a text model has the context.
     *
     * @param fromUser true if the user wrote the message, false if a model wrote it
     * @param text the message
     */
    public record Turn(boolean fromUser, String text) {}

    private static final int DEFAULT_MAX_OUTPUT_TOKENS = 1024;
    private static final int DEFAULT_IMAGE_COUNT = 1;
    private static final int DEFAULT_DURATION_SECONDS = 5;

    private final String requestId;
    private final String userId;
    private final Modality modality;
    private final String prompt;
    private final List<Turn> history;
    private final Tier tier;
    private final String modelId;
    private final int maxOutputTokens;
    private final int imageCount;
    private final int durationSeconds;
    private final boolean confirmed;

    /**
     * Copy the values out of a builder that has already checked them, and fill in the default of every number the caller did not set.
     *
     * @param builder the builder that holds the checked values
     */
    private GenerationRequest(Builder builder) {
        this.requestId = UUID.randomUUID().toString();
        this.userId = builder.userId;
        this.modality = builder.modality;
        this.prompt = builder.prompt;
        this.history = List.copyOf(builder.history);
        this.tier = builder.tier;
        this.modelId = builder.modelId;
        this.maxOutputTokens = builder.maxOutputTokens == null ? DEFAULT_MAX_OUTPUT_TOKENS : builder.maxOutputTokens;
        this.imageCount = builder.imageCount == null ? DEFAULT_IMAGE_COUNT : builder.imageCount;
        this.durationSeconds = builder.durationSeconds == null ? DEFAULT_DURATION_SECONDS : builder.durationSeconds;
        this.confirmed = builder.confirmed;
    }

    /**
     * Start building a request. The three arguments are the values every request must have.
     * Everything else is optional and is set on the builder that is returned.
     *
     * @param userId who is asking
     * @param modality what kind of content is wanted
     * @param prompt what the user typed
     * @return a builder that holds the three values
     */
    public static Builder builder(String userId, Modality modality, String prompt) {
        return new Builder(userId, modality, prompt);
    }

    /**
     * Get the identifier of this request.
     *
     * @return a random identifier that no other request has
     */
    public String requestId() {
        return requestId;
    }

    /**
     * Get the user who is asking.
     *
     * @return the user's identifier
     */
    public String userId() {
        return userId;
    }

    /**
     * Get the kind of content the user wants.
     *
     * @return the modality
     */
    public Modality modality() {
        return modality;
    }

    /**
     * Get what the user typed.
     *
     * @return the prompt
     */
    public String prompt() {
        return prompt;
    }

    /**
     * Get the earlier messages of the conversation, oldest first.
     *
     * @return a list that cannot be modified; empty if there is no history
     */
    public List<Turn> history() {
        return history;
    }

    /**
     * Get the tier the user picked.
     *
     * @return the tier, or empty if the user left the choice to the application
     */
    public Optional<Tier> tier() {
        return Optional.ofNullable(tier);
    }

    /**
     * Get the model the user asked for by name. A request that names a model ignores the tier.
     *
     * @return the model's identifier, or empty if the user named no model
     */
    public Optional<String> modelId() {
        return Optional.ofNullable(modelId);
    }

    /**
     * Get the most tokens a text model may write for this request.
     *
     * @return the limit; the default if the caller set none
     */
    public int maxOutputTokens() {
        return maxOutputTokens;
    }

    /**
     * Get how many pictures an image model should produce.
     *
     * @return the number of pictures; the default if the caller set none
     */
    public int imageCount() {
        return imageCount;
    }

    /**
     * Get how long the video should be.
     *
     * @return the length in seconds; the default if the caller set none
     */
    public int durationSeconds() {
        return durationSeconds;
    }

    /**
     * Tell whether the user has already accepted the price of this request.
     *
     * @return true if the user accepted the price
     */
    public boolean confirmed() {
        return confirmed;
    }

    /**
     * Count the characters that are sent to the model: the prompt plus the whole history.
     * The price estimate of a text request is based on this number.
     *
     * @return the number of characters
     */
    public long inputChars() {
        long chars = prompt.length();
        for (Turn turn : history) {
            chars += turn.text().length();
        }
        return chars;
    }

    /**
     * Builder pattern: the Builder.
     * It collects the values of a request one call at a time and checks all of them in {@link #build}.
     * Every method that sets a value returns the builder itself, so the calls can be enhanced.
     */
    public static final class Builder {
        private final String userId;
        private final Modality modality;
        private final String prompt;
        private final List<Turn> history = new ArrayList<>();
        private Tier tier;
        private String modelId;
        // Interger, not int: null means "the caller did not set this option".
        private Integer maxOutputTokens;
        private Integer imageCount;
        private Integer durationSeconds;
        private boolean confirmed;

        /**
         * Keep the three required values. Only {@link GenerationRequest#builder} calls this.
         *
         * @param userId who is asking
         * @param modality what kind of content is wanted
         * @param prompt what the user typed
         */
        private Builder(String userId, Modality modality, String prompt) {
            this.userId = userId;
            this.modality = modality;
            this.prompt = prompt;
        }

        /**
         * Pick a tier. Without this call the application uses its default tier.
         *
         * @param tier the tier the user picked
         * @return this builder
         */
        public Builder tier(Tier tier) {
            this.tier = tier;
            return this;
        }

        /**
         * Ask for one model by name instead of a tier.
         *
         * @param modelId the identifier of the model in the catalog
         * @return this builder
         */
        public Builder model(String modelId) {
            this.modelId = modelId;
            return this;
        }

        /**
         * Add one earlier message of the conversation. Call it per message, oldest first.
         * Text requests only.
         *
         * @param fromUser true if the user wrote the message, false if a model wrote it
         * @param text the message
         * @return this builder
         */
        public Builder addTurn(boolean fromUser, String text) {
            history.add(new Turn(fromUser, text));
            return this;
        }

        /**
         * Limit how many tokens the model may write. Text requests only.
         *
         * @param maxOutputTokens the limit, larger than zero
         * @return this builder
         */
        public Builder maxOutputTokens(int maxOutputTokens) {
            this.maxOutputTokens = maxOutputTokens;
            return this;
        }

        /**
         * Set how many pictures to produce. Image requests only.
         *
         * @param imageCount the number of pictures, larger than zero
         * @return this builder
         */
        public Builder imageCount(int imageCount) {
            this.imageCount = imageCount;
            return this;
        }

        /**
         * Set how long the video should be. Video requests only.
         *
         * @param durationSeconds the length in seconds, larger than zero
         * @return this builder
         */
        public Builder durationSeconds(int durationSeconds) {
            this.durationSeconds = durationSeconds;
            return this;
        }

        /**
         * Record whether the user has accepted the price that was shown for this request.
         *
         * @param confirmed true if the user accepted the price
         * @return this builder
         */
        public Builder confirmed(boolean confirmed) {
            this.confirmed = confirmed;
            return this;
        }

        /**
         * Check the collected values and create the request.
         *
         * @return a request that can no longer change
         * @throws IllegalArgumentException if a required value is missing, an option does not belong to the modality, or a number is no larger than zero
         */
        public GenerationRequest build() {
            require(userId != null && !userId.isBlank(), "userId is required");
            require(modality != null, "modality is required");
            require(prompt != null && !prompt.isBlank(), "prompt is required");
            require(maxOutputTokens == null || modality == Modality.TEXT,
                    "maxOutputTokens applies to text only");
            require(history.isEmpty() || modality == Modality.TEXT, "history applies to text only");
            require(imageCount == null || modality == Modality.IMAGE,
                    "imageCount applies to images only");
            require(durationSeconds == null || modality == Modality.VIDEO,
                    "durationSeconds applies to video only");
            require(maxOutputTokens == null || maxOutputTokens > 0,
                    "maxOutputTokens must be positive");
            require(imageCount == null || imageCount > 0, "imageCount must be positive");
            require(durationSeconds == null || durationSeconds > 0,
                    "durationSeconds must be positive");
            return new GenerationRequest(this);
        }

        /**
         * Stop with an exception unless a condition holds.
         *
         * @param condition what must be true
         * @param message what to tell the caller if it is not
         * @throws IllegalArgumentException if the condition is false
         */
        private static void require(boolean condition, String message) {
            if (!condition) {
                throw new IllegalArgumentException(message);
            }
        }
    }

}














