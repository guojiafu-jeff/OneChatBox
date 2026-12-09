/**
 * File Name: ModelSelectionHandler.java
 * Description: The first link of the chain: it finds the model a request asks for.
 */

package modelrouter.routing;

import java.util.Optional;
import modelrouter.catalog.ModelCatalog;
import modelrouter.catalog.ModelSpec;
import modelrouter.core.GenerationResult;

/**
 * The link that chooses the model.
 * Chain of Responsibility pattern: a ConcreteHandler.
 * It stops the chain when the catalog has no model that fits the request.
 */
public final class ModelSelectionHandler extends RoutingHandler {

    private final ModelCatalog catalog;

    /**
     * Create the link.
     *
     * @param catalog the models a request can get
     */
    public ModelSelectionHandler(ModelCatalog catalog) {
        this.catalog = catalog;
    }

    /**
     * Find the model for the request and write it into the context.
     * Product rules 1 and 2 (the tier, a model the user named) are applied by the catalog.
     *
     * @param context the request
     * @return a rejection if no model fits, otherwise the result of the rest of the chain
     */
    @Override
    public GenerationResult handle(RoutingContext context) {
        Optional<ModelSpec> model = catalog.modelFor(context.request());
        if (model.isEmpty()) {
            return GenerationResult.rejected(GenerationResult.Reason.NO_MODEL);
        }
        context.setModel(model.get());
        return passOn(context);
    }

}
