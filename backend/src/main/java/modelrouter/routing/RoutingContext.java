/**
 * File Name: RoutingContext.java
 * Description: What the handlers of one chain share while one request travels through them.
 */

package modelrouter.routing;

import modelrouter.catalog.ModelSpec;
import modelrouter.core.GenerationListener;
import modelrouter.core.GenerationRequest;
import modelrouter.core.Money;

/**
 * The note that travels along the chain together with one request.
 * It carries the request and the listener, and the two things that an early handler works out and a later handler needs: the chosen model and the estimated cost.
 */
public final class RoutingContext {

    private final GenerationRequest request;
    private final GenerationListener listener;
    private ModelSpec model;
    private Money estimate;

    /**
     * Create the context of one request.
     *
     * @param request what the user asked for
     * @param listener receives partial text and progress while the request is running
     * @throws IllegalArgumentException if the request or the listener is missing
     */
    public RoutingContext(GenerationRequest request, GenerationListener listener) {
        if (request == null || listener == null) {
            throw new IllegalArgumentException("a request and a listener are required");
        }
        this.request = request;
        this.listener = listener;
    }

    /**
     * Give the request.
     *
     * @return the request this context belongs to
     */
    public GenerationRequest request() {
        return request;
    }

    /**
     * Give the listener.
     *
     * @return the listener the caller passed in
     */
    public GenerationListener listener() {
        return listener;
    }

    /**
     * Give the model that was chosen for the request.
     *
     * @return the model, or null as long as no handler has chosen one
     */
    public ModelSpec model() {
        return model;
    }

    /**
     * Write down the model that was chosen for the request.
     *
     * @param model the chosen model
     */
    public void setModel(ModelSpec model) {
        this.model = model;
    }

    /**
     * Give the estimated cost of the request.
     *
     * @return the most the request can cost, or null as long as no handler has worked it out
     */
    public Money estimate() {
        return estimate;
    }

    /**
     * Write down the estimated cost of the request.
     *
     * @param estimate the most the request can cost
     */
    public void setEstimate(Money estimate) {
        this.estimate = estimate;
    }

}














