/**
 * File Name: ModelSpec.java
 * Description: One line of the model catalog: a model, its price and the providers that offer it.
 */

package modelrouter.catalog;

import java.util.List;
import modelrouter.core.Modality;
import modelrouter.core.Tier;

/**
 * One line of the model catalog: what the model is, how it is billed and who can serve it.
 * Strategy pattern: this record is the Context.
 * It holds one {@link PricingRule}, and the code that needs a price gets the rule from {@link #pricing} without knowing which rule it is.
 *
 * @param id our own name for the model
 * @param displayName the name that is shown to the user
 * @param modality the kind of content the model produces
 * @param tier the price level the model belongs to
 * @param pricing how the model is billed
 * @param offers the providers that can serve the model, in the order they are tried
 */
public record ModelSpec(String id, String displayName, Modality modality, Tier tier, PricingRule pricing, List<Offer> offers) {

    /**
     * One provider that can serve a model.
     *
     * @param providerId the provider's identifier
     * @param upstreamModel the name this provider uses for the model
     */
    public record Offer(String providerId, String upstreamModel) {}

    /**
     * Check the values and keep a private copy of the list of offers.
     *
     * @throws IllegalArgumentException if a value is missing or the model has no offer
     */
    public ModelSpec {                      // this is a compact constructor
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id is required");
        }
        if (modality == null || tier == null || pricing == null) {
            throw new IllegalArgumentException("modality, tier and pricing are required");
        }
        if (offers == null || offers.isEmpty()) {
            throw new IllegalArgumentException("a model needs at least one offer");
        }
        offers = List.copyOf(offers);
    }

}













