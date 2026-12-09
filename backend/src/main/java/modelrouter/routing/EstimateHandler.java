/**
 * File Name: EstimateHandler.java
 * Description: The link of the chain that works out the most a request can cost.
 */

package modelrouter.routing;

import modelrouter.core.GenerationResult;

/**
 * The link that estimates the cost.
 * Chain of Responsibility pattern: a ConcreteHandler.
 */
public final class EstimateHandler extends RoutingHandler {

    /**
     * Ask the pricing rule of the chosen model for the estimate and write it into the context.
     *
     * @param context the request and the chosen model
     * @return the result of the rest of the chain
     */
    @Override
    public GenerationResult handle(RoutingContext context) {
        context.setEstimate(context.model().pricing().estimate(context.request()));
        return passOn(context);
    }
}
