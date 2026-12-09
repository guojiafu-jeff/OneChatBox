/**
 * File Name: PricingRule.java
 * Description: The interface every pricing rule implements: what a request costs.
 */

package modelrouter.catalog;

import modelrouter.core.GenerationRequest;
import modelrouter.core.Money;
import modelrouter.core.Usage;

/**
 * Strategy pattern: this interface is the Strategy.
 * A pricing rule knows how one model is billed.
 * Models are billed by different units (tokens, pictures, seconds), so each unit gets its own implementation.
 * The code that needs a price calls the two methods below and does not know which implementation it is talking to.
 */
public interface PricingRule {

    /**
     * Work out the most a request can cost.
     * The answer is known before any provider is called.
     * It is the amount that is put on hold in the user's wallet.
     *
     * @param request the request to price
     * @return the upper bound of the cost
     */
    Money estimate(GenerationRequest request);

    /**
     * Work out what a finished request really cost.
     *
     * @param usage what the provider reports it used
     * @return the cost of that usage
     */
    Money actual(Usage usage);

}
