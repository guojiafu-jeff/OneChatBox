/**
 * File Name: RoutingHandler.java
 * Description: The base class of every link of the chain a request travels through.
 */

package modelrouter.routing;

import modelrouter.core.GenerationResult;

/**
 * One link of the chain.
 * Chain of Responsibility pattern: this class is the Handler.
 * A link either gives the result itself, and the chain stops there, or it passes the request on to the next link.
 */
public abstract class RoutingHandler {

    private RoutingHandler next;

    /**
     * Put a handler after this one.
     *
     * @param nextHandler the handler that comes after this one
     * @return the handler that was passed in, so that the next call can go on from there
     * @throws IllegalArgumentException if the handler is missing
     */
    public final RoutingHandler linkTo(RoutingHandler nextHandler) {
        if (nextHandler == null) {
            throw new IllegalArgumentException("the next handler is required");
        }
        this.next = nextHandler;
        return nextHandler;
    }

    /**
     * Do the part of the work that belongs to this link.
     *
     * @param context the request, and what earlier links worked out
     * @return the result, given by this link or by a later one
     */
    public abstract GenerationResult handle(RoutingContext context);

    /**
     * Pass the request on to the next link.
     *
     * @param context the request, and what earlier links worked out
     * @return the result that the rest of the chain gives
     * @throws IllegalStateException if this is the last link, so that nobody gave a result
     */
    protected final GenerationResult passOn(RoutingContext context) {
        if (next == null) {
            throw new IllegalStateException("the chain ended before any handler gave a result");
        }
        return next.handle(context);
    }

}














