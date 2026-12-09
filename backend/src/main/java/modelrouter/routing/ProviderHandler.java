/**
 * File Name: ProviderHandler.java
 * Description: The last link of the chain: it calls the providers that offer the chosen model.
 */

package modelrouter.routing;

import java.util.Optional;
import modelrouter.catalog.ModelSpec;
import modelrouter.core.GenerationListener;
import modelrouter.core.GenerationResult;
import modelrouter.provider.CircuitBreaker;
import modelrouter.provider.ModelProvider;
import modelrouter.provider.ProviderException;
import modelrouter.provider.ProviderRegistry;
import modelrouter.provider.ProviderResult;

/**
 * The link that calls the providers.
 * Chain of Responsibility pattern: a ConcreteHandler, and the last one: it always gives the result itself.
 * Circuit Breaker pattern: this class is the caller.
 * It asks the breaker of a provider before every call and tells it afterwards how the call went.
 */
public final class ProviderHandler extends RoutingHandler {

    private final ProviderRegistry registry;

    /**
     * Create the link.
     *
     * @param registry the providers that are switched on, and their circuit breakers
     */
    public ProviderHandler(ProviderRegistry registry) {
        this.registry = registry;
    }

    /**
     * Try the offers of the chosen model in order until one provider succeeds.
     * Product rule 9: after an outage the next provider is tried.
     * Product rule 10: a provider whose breaker is open is skipped.
     * Product rule 11: refused content is not sent to another provider.
     * Product rule 12: once text was shown to the user, no other provider starts again.
     *
     * @param context the request and the chosen model
     * @return the completed result, or a failure that says why no provider produced one
     */
    @Override
    public GenerationResult handle(RoutingContext context) {
        ModelSpec model = context.model();
        ChunkCounter counter = new ChunkCounter(context.listener());
        for (ModelSpec.Offer offer : model.offers()) {
            Optional<ModelProvider> provider = registry.providerOf(offer.providerId());
            if (provider.isEmpty()) {
                continue;
            }
            CircuitBreaker breaker = registry.breakerOf(offer.providerId());
            if (!breaker.allowRequest()) {
                continue;
            }
            try {
                ProviderResult result = provider.get().generate(offer.upstreamModel(), context.request(), counter);
                breaker.recordSuccess();
                return GenerationResult.completed(model.id(), offer.providerId(), result.output(), result.usage());
            } catch (ProviderException e) {
                if (!e.isRetryable()) {
                    return GenerationResult.failed(GenerationResult.Reason.REFUSED);
                }
                breaker.recordFailure();
                if (counter.chunks > 0) {
                    break;
                }
            }
        }
        return GenerationResult.failed(GenerationResult.Reason.PROVIDERS_UNAVAILABLE);
    }

    /**
     * A listener that hands everything on to the real listener and counts the pieces of text.
     * The count tells the handler whether the user has already seen a part of the answer.
     */
    private static final class ChunkCounter implements GenerationListener {

        private final GenerationListener target;
        private int chunks;

        /**
         * Create a counter in front of a listener.
         *
         * @param target the listener of the caller
         */
        private ChunkCounter(GenerationListener target) {
            this.target = target;
        }

        /**
         * Count the piece of text and hand it on.
         *
         * @param text the next piece of the answer
         */
        @Override
        public void onChunk(String text) {
            chunks++;
            target.onChunk(text);
        }

        /**
         * Hand the progress message on.
         *
         * @param message what the provider is doing now
         */
        @Override
        public void onProgress(String message) {
            target.onProgress(message);
        }
    }

}











