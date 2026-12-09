/**
 * File Name: TestModelCatalog.java
 * Description: Unit tests of ModelCatalog and ModelSpec: which model a request gets.
 */

package modelrouter.catalog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import modelrouter.core.GenerationRequest;
import modelrouter.core.Modality;
import modelrouter.core.Money;
import modelrouter.core.Tier;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests of the catalog: which model a request gets, and what the catalog refuses to hold.
 */
public class TestModelCatalog {

    private static final String USER = "jeff";
    // The price plays no part in choosing a model, so one rule serves every model here.
    private static final PricingRule PRICE = new PerImagePricing(Money.ofDollars("0.01"));

    private ModelCatalog catalog;

    /**
     * Create a model with a single offer, from a provider called alpha.
     *
     * @param id the model's identifier, also used as its display name
     * @param modality the kind of content the model produces
     * @param tier the tier the model belongs to
     * @return the model
     */
    private static ModelSpec model(String id, Modality modality, Tier tier) {
        return new ModelSpec(
                id, id, modality, tier, PRICE, List.of(new ModelSpec.Offer("alpha", "a-" + id)));
    }

    /**
     * Fill a small catalog before every test. Two text models share the balanced tier.
     */
    @Before
    public void setUp() {
        catalog = new ModelCatalog()
                .add(model("text-saver", Modality.TEXT, Tier.SAVER))
                .add(model("text-balanced", Modality.TEXT, Tier.BALANCED))
                .add(model("text-balanced-2", Modality.TEXT, Tier.BALANCED))
                .add(model("video-balanced", Modality.VIDEO, Tier.BALANCED));
    }

    /**
     * Product rule 1: a request without a tier gets the balanced tier.
     */
    @Test
    public void testRequestWithoutATierGetsTheBalancedTier() {
        GenerationRequest request = GenerationRequest.builder(USER, Modality.TEXT, "hello").build();

        assertEquals("text-balanced", catalog.modelFor(request).orElseThrow().id());
    }

    /**
     * The first model added for a modality and a tier is the default model of that tier.
     */
    @Test
    public void testFirstModelAddedForATierIsItsDefault() {
        GenerationRequest saver = GenerationRequest.builder(USER, Modality.TEXT, "hello")
                .tier(Tier.SAVER)
                .build();
        GenerationRequest balanced = GenerationRequest.builder(USER, Modality.TEXT, "hello")
                .tier(Tier.BALANCED)
                .build();

        assertEquals("text-saver", catalog.modelFor(saver).orElseThrow().id());
        assertEquals("text-balanced", catalog.modelFor(balanced).orElseThrow().id());
    }

    /**
     * Product rule 2: a model that the request names wins over the tier.
     */
    @Test
    public void testNamedModelWinsOverTheTier() {
        GenerationRequest request = GenerationRequest.builder(USER, Modality.TEXT, "hello")
                .tier(Tier.SAVER)
                .model("text-balanced-2")
                .build();

        assertEquals("text-balanced-2", catalog.modelFor(request).orElseThrow().id());
    }

    /**
     * No model fits: an unknown name, a model that produces another kind of content, a tier or a modality the catalog has nothing for.
     */
    @Test
    public void testNoModelFits() {
        GenerationRequest unknownName = GenerationRequest.builder(USER, Modality.TEXT, "hello")
                .model("no-such-model")
                .build();
        GenerationRequest wrongModality = GenerationRequest.builder(USER, Modality.TEXT, "hello")
                .model("video-balanced")
                .build();
        GenerationRequest emptyTier = GenerationRequest.builder(USER, Modality.TEXT, "hello")
                .tier(Tier.BEST)
                .build();
        GenerationRequest emptyModality =
                GenerationRequest.builder(USER, Modality.IMAGE, "a red bicycle").build();

        assertTrue(catalog.modelFor(unknownName).isEmpty());
        assertTrue(catalog.modelFor(wrongModality).isEmpty());
        assertTrue(catalog.modelFor(emptyTier).isEmpty());
        assertTrue(catalog.modelFor(emptyModality).isEmpty());
    }

    /**
     * The catalog refuses a second model with the same id, and a model that nobody offers.
     */
    @Test
    public void testRejectsADuplicateIdAndAModelWithoutOffers() {
        assertThrows(IllegalArgumentException.class,
                () -> catalog.add(model("text-saver", Modality.TEXT, Tier.BEST)));
        assertThrows(IllegalArgumentException.class,
                () -> new ModelSpec("lonely", "Lonely", Modality.TEXT, Tier.BEST, PRICE, List.of()));
        assertEquals(4, catalog.all().size());
    }

    /**
     * A model keeps its own copy of the offers, in the order they were given.
     * That order is the order in which the providers will be tried.
     */
    @Test
    public void testOffersKeepTheirOrderAndCannotBeChanged() {
        List<ModelSpec.Offer> offers = new ArrayList<>();
        offers.add(new ModelSpec.Offer("alpha", "a-text"));
        offers.add(new ModelSpec.Offer("beta", "b-text"));
        ModelSpec spec =
                new ModelSpec("text-best", "Text A", Modality.TEXT, Tier.BEST, PRICE, offers);

        offers.clear();

        assertEquals(2, spec.offers().size());
        assertEquals("alpha", spec.offers().get(0).providerId());
        assertEquals("b-text", spec.offers().get(1).upstreamModel());
        assertThrows(UnsupportedOperationException.class, () -> spec.offers().clear());
    }
}


