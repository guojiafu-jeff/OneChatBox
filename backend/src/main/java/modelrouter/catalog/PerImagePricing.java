/**
 * File Name: PerImagePricing.java
 * Description: The pricing rule of image models: a fixed price for every picture.
 */

package modelrouter.catalog;

import modelrouter.core.GenerationRequest;
import modelrouter.core.Money;
import modelrouter.core.Usage;

/**
 * Strategy pattern: a ConcreteStrategy
 * An image model is billed by the picture.
 * The request says how many pictures are wanted, so the estimate is already the exact price.
 *
 * @param perImage the price of one picture
 */
public record PerImagePricing(Money perImage) implements PricingRule {

    /**
     * Price the picture a request asks for.
     *
     * @param request the request to price
     * @return the price of one picture times the number of pictures asked for
     */
    @Override
    public Money estimate(GenerationRequest request) {
        return perImage.times(request.imageCount());
    }

    /**
     * Price the pictures that were really produced.
     *
     * @param usage what the provider reports it used
     * @return the price of one picture times the number of pictures produced
     */
    @Override
    public Money actual(Usage usage) {
        return perImage.times(usage.images());
    }

}












