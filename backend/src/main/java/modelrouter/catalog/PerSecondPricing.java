/**
 * File Name: PerSecondPricing.java
 * Description: The pricing rule of video models: a fixed price for every second of video.
 */

package modelrouter.catalog;

import modelrouter.core.GenerationRequest;
import modelrouter.core.Money;
import modelrouter.core.Usage;

/**
 * Strategy pattern：a ConcreteStrategy
 * A video model is billed by the second of video.
 * The request says how long the video should be, so the estimate is already the exact price.
 *
 * @param perSecond the price of one second of video
 */
public record PerSecondPricing(Money perSecond) implements PricingRule {

    /**
     * Price the video a request asks for.
     *
     * @param request the request to price
     * @return the price of one second times the number of seconds asked for
     */
    @Override
    public Money estimate(GenerationRequest request) {
        return perSecond.times(request.durationSeconds());
    }

    /**
     * Price the video that was really produced.
     *
     * @param usage what the provider reports it used
     * @return the price of one second times the number of seconds produced
     */
    @Override
    public Money actual(Usage usage) {
        return perSecond.times(usage.seconds());
    }

}






