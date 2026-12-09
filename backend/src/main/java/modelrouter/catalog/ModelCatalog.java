/**
 * File Name: ModelCatalog.java
 * Description: The catalog of models, and the one rule that picks the model for a request.
 */

package modelrouter.catalog;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import modelrouter.core.GenerationRequest;
import modelrouter.core.Modality;
import modelrouter.core.Tier;

/**
 * The models the application can send a request to.
 * The catalog is data: a new model, another price or a model moved to another tier is one changed line where the catalog is filled, and no change to the code that uses it.
 * The first model added for a modality and a tier is the default model of that tier.
 */
public final class ModelCatalog {

    private static final Tier DEFAULT_TIER = Tier.BALANCED;

    // LinkedHashMap (not HashMap): it remembers the order in which the models were added.
    private final Map<String, ModelSpec> models = new LinkedHashMap<>();

    /**
     * Add a model to the catalog.
     *
     * @param model the model to add
     * @return this catalog, so that the calls can be chained
     * @throws IllegalArgumentException if the catalog already has a model with the same id
     */
    public ModelCatalog add(ModelSpec model) {
        if (models.containsKey(model.id())) {
            throw new IllegalArgumentException("duplicate model id: " + model.id());
        }
        models.put(model.id(), model);
        return this;
    }

    /**
     * Find a model by its identifier.
     *
     * @param id the identifier to look for
     * @return the model, or empty if the catalog has no model with this identifier
     */
    public Optional<ModelSpec> byId(String id) {
        return Optional.ofNullable(models.get(id));
    }

    /**
     * Find the default model of a tier: the first model added for the modality and the tier.
     *
     * @param modality the kind of content that is wanted
     * @param tier the price level that is wanted
     * @return the model, or empty if the catalog has no model for this modality and tier
     */
    public Optional<ModelSpec> defaultFor(Modality modality, Tier tier) {
        for (ModelSpec model : models.values()) {
            if (model.modality() == modality && model.tier() == tier) {
                return Optional.of(model);
            }
        }
        return Optional.empty();
    }

    /**
     * Find the model a request asks for.
     * The rules lives in this method and nowhere else:
     * a model that the request names wins over the tier;
     * otherwise the default model of the tier is used, and a request without a tier gets the balanced tier.
     * A named model that produces another kind of content than the request wants does not fit.
     *
     * @param request the request to find a model for
     * @return the model, or empty if no model fits
     */
    public Optional<ModelSpec> modelFor(GenerationRequest request) {
        Optional<ModelSpec> model = request.modelId().isPresent() ? byId(request.modelId().get()) : defaultFor(request.modality(), request.tier().orElse(DEFAULT_TIER));
        return model.filter(spec -> spec.modality() == request.modality());
    }

    /**
     * List every model, in the order they were added.
     *
     * @return a list that cannot be modified
     */
    public List<ModelSpec> all() {
        return List.copyOf(models.values());
    }

}











