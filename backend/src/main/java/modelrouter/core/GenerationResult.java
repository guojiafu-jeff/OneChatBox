/**
 * File Name: GenerationResult.java
 * Description: The outcome of one generation request: how it ended and what came out of it.
 */

package modelrouter.core;

/**
 * The outcome of one request.
 * Which fields are filled depends on the status, the others are null (or zero for the cost).
 * Create results with the static methods below, one per status.
 * Immutable.
 *
 * @param status how the request ended
 * @param reason why it was rejected or failed. (null for the other two statuses)
 * @param modelId the model that was chosen; null if the request was rejected or failed
 * @param providerId the provider that produced the output; null unless completed
 * @param output the generated text, or the address of the image or video; null unless completed
 * @param usage what the provider reports it used; null unless completed
 * @param cost the amount charged if completed, the estimate if confirmation is needed, else zero
 */
public record GenerationResult(
        Status status,
        Reason reason,
        String modelId,
        String providerId,
        String output,
        Usage usage,
        Money cost) {

    /** How a request has ended. */
    public enum Status {
        /** The content was generated and paid for. */
        COMPLETED,

        /** The price is above the user's confirm line; nothing has been generated or charged. */
        NEEDS_CONFIRMATION,

        /** The request was stopped before any provider was called. */
        REJECTED,

        /** A provider was called but no content came out of it. */
        FAILED,
    }

    /** Why a request was rejected or failed. */
    public enum Reason {
        /** No model fits the request. */
        NO_MODEL,

        /** The balance cannot cover the estimated cost. */
        INSUFFICIENT_BALANCE,

        /** The request would take the user's spending over the limit the user set. */
        SPENDING_LIMIT,

        /** Every provider of the model failed or is being skipped. */
        PROVIDERS_UNAVAILABLE,

        /** A provider refused the content of the request. */
        REFUSED,
    }

    /**
     * Create the result of a request that produced content.
     * The cost starts at zero and is filled in by {@link #withCost} once the request has been billed.
     *
     * @param modelId the model that was used
     * @param providerId the provider that produced the output
     * @param output the generated text, or the address of the image or video
     * @param usage what the provider reports it used
     * @return a completed result
     */
    public static GenerationResult completed(String modelId, String providerId, String output, Usage usage) {
        return new GenerationResult(Status.COMPLETED, null, modelId, providerId, output, usage, Money.ZERO);    // Money.ZERO is a placeholder, the billing step sets the real cost with withCost.
    }

    /**
     * Create the result of a request that must be confirmed by the user before it runs.
     *
     * @param modelId the model that would be used
     * @param estimate the price the user is asked to accept
     * @return a result that carries the estimate as its cost
     */
    public static GenerationResult needsConfirmation(String modelId, Money estimate) {
        return new GenerationResult(Status.NEEDS_CONFIRMATION, null, modelId, null, null, null, estimate);
    }

    /**
     * Create the result of a request that was stopped before any provider was called.
     *
     * @param reason why it was stopped
     * @return a rejected result
     */
    public static GenerationResult rejected(Reason reason) {
        return new GenerationResult(Status.REJECTED, reason, null, null, null, null, Money.ZERO);
    }

    /**
     * Create the result of a request whose provider calls produced no content.
     *
     * @param reason why no content came out
     * @return a failed result
     */
    public static GenerationResult failed(Reason reason) {
        return new GenerationResult(Status.FAILED, reason, null, null, null, null, Money.ZERO);
    }

    /**
     * Copy this result with another cost.
     * A result cannot be changed, so billing a completed request produces a new result.
     *
     * @param actualCost the amount that was charged
     * @return a copy of this result that carries the given cost
     */
    public GenerationResult withCost(Money actualCost) {
        return new GenerationResult(status, reason, modelId, providerId, output, usage, actualCost);
    }

}









