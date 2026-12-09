/**
 * File Name: TestGenerationService.java
 * Description: End-to-end tests: requests go in through GenerationService and travel the chain.
 */

package modelrouter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import modelrouter.catalog.ModelCatalog;
import modelrouter.catalog.ModelSpec;
import modelrouter.catalog.PerImagePricing;
import modelrouter.catalog.PerSecondPricing;
import modelrouter.catalog.PerTokenPricing;
import modelrouter.core.GenerationListener;
import modelrouter.core.GenerationRequest;
import modelrouter.core.GenerationResult;
import modelrouter.core.GenerationResult.Reason;
import modelrouter.core.GenerationResult.Status;
import modelrouter.core.Modality;
import modelrouter.core.Money;
import modelrouter.core.Tier;
import modelrouter.core.Usage;
import modelrouter.provider.CircuitBreaker;
import modelrouter.provider.ModelProvider;
import modelrouter.provider.ProviderException;
import modelrouter.provider.ProviderRegistry;
import modelrouter.provider.ProviderResult;
import modelrouter.provider.SimulatedProvider;
import modelrouter.wallet.Accounts;
import modelrouter.wallet.BudgetPolicy;
import modelrouter.wallet.InMemoryLedger;
import modelrouter.wallet.LedgerEntry;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests of the whole backend through its single entry.
 * Every test sends requests the way a user interface would and looks at the result, the balance and the ledger.
 */
public class TestGenerationService {

    private static final String USER = "jeff";
    private static final GenerationListener SILENT = text -> { };

    private AtomicLong clock;
    private SimulatedProvider alpha;
    private SimulatedProvider beta;
    private ModelCatalog catalog;
    private ProviderRegistry registry;
    private Accounts accounts;
    private GenerationService service;

    /**
     * Before every test: two providers, alpha and beta; one model for text, one for images and one for video; a clock the test can move; and a user with five dollars.
     */
    @Before
    public void setUp() {
        clock = new AtomicLong(1_000_000L);
        alpha = new SimulatedProvider("alpha");
        beta = new SimulatedProvider("beta");
        registry = new ProviderRegistry(clock::get);
        registry.register(alpha);
        registry.register(beta);
        catalog = new ModelCatalog()
                .add(new ModelSpec("text-balanced", "Text B", Modality.TEXT, Tier.BALANCED,
                        new PerTokenPricing(Money.ofDollars("3"), Money.ofDollars("15")),
                        List.of(new ModelSpec.Offer("alpha", "a-text"),
                                new ModelSpec.Offer("beta", "b-text"))))
                .add(new ModelSpec("image-best", "Image A", Modality.IMAGE, Tier.BEST,
                        new PerImagePricing(Money.ofDollars("0.08")),
                        List.of(new ModelSpec.Offer("alpha", "a-image"))))
                .add(new ModelSpec("video-balanced", "Video B", Modality.VIDEO, Tier.BALANCED,
                        new PerSecondPricing(Money.ofDollars("0.24")),
                        List.of(new ModelSpec.Offer("alpha", "a-video"),
                                new ModelSpec.Offer("beta", "b-video"))));
        accounts = new Accounts(new InMemoryLedger(), clock::get);
        service = new GenerationService(catalog, registry, accounts);
        service.topUp(USER, Money.ofDollars("5.00"));
    }

    /**
     * Create a text request with the prompt "hello world" and no tier.
     *
     * @return a new request; every call gives a request with an id of its own
     */
    private static GenerationRequest textRequest() {
        return GenerationRequest.builder(USER, Modality.TEXT, "hello world").build();
    }

    /**
     * Create a request for one image of the best tier. It costs $0.08.
     *
     * @return a new request; every call gives a request with an id of its own
     */
    private static GenerationRequest imageRequest() {
        return GenerationRequest.builder(USER, Modality.IMAGE, "a red bike").tier(Tier.BEST).build();
    }

    /**
     * The simple methods of the entry hand the question on to the right object: the balance, the budget policy and the list of models.
     */
    @Test
    public void testBalancePolicyAndModelsAreReachedThroughTheService() {
        BudgetPolicy policy = new BudgetPolicy(Money.ofDollars("2"), Money.ofDollars("20"), Duration.ofDays(7));

        assertEquals(Money.ofDollars("5.00"), service.balanceOf(USER));
        assertEquals(BudgetPolicy.DEFAULT, service.budgetPolicyOf(USER));
        service.updateBudgetPolicy(USER, policy);
        assertEquals(policy, service.budgetPolicyOf(USER));
        assertEquals(3, service.models().size());
        assertEquals("text-balanced", service.models().get(0).id());
    }

    /**
     * One text request travels the whole chain.
     * The words reach the listener while the request is running, the charge follows the tokens that were really used, and nothing stays on hold.
     * The request names no tier, so it gets the balanced model (product rule 1).
     */
    @Test
    public void testTextIsStreamedAndChargedByWhatWasUsed() {
        List<String> chunks = new ArrayList<>();
        GenerationRequest request = textRequest();

        GenerationResult result = service.generate(request, chunks::add);

        assertTrue(request.tier().isEmpty());
        assertEquals(Status.COMPLETED, result.status());
        assertEquals("text-balanced", result.modelId());
        assertEquals("alpha", result.providerId());
        assertEquals(List.of("Echo ", "from ", "a-text: ", "hello ", "world "), chunks);
        assertEquals("Echo from a-text: hello world", result.output());
        assertEquals(Usage.ofTokens(2, 5), result.usage());
        assertEquals(new Money(81), result.cost());
        assertEquals(Money.ofDollars("4.999919"), service.balanceOf(USER));
        assertEquals(Money.ZERO, accounts.walletOf(USER).held());
    }

    /**
     * Product rule 5: the price of an image is known before the image is made.
     * The quote, the charge and the ledger entry show the same amount, and the ledger says which model and which provider did the work.
     */
    @Test
    public void testAnImageCostsWhatTheQuoteSaid() {
        GenerationRequest request = imageRequest();
        Money quote = service.quote(request).orElseThrow();

        GenerationResult result = service.generate(request, SILENT);

        assertEquals(Money.ofDollars("0.08"), quote);
        assertEquals(Status.COMPLETED, result.status());
        assertEquals(quote, result.cost());
        List<LedgerEntry> ledger = service.ledgerOf(USER);
        assertEquals(2, ledger.size());
        assertEquals(LedgerEntry.Type.TOP_UP, ledger.get(0).type());
        assertEquals(LedgerEntry.Type.CHARGE, ledger.get(1).type());
        assertEquals(quote, ledger.get(1).amount());
        assertEquals("image-best", ledger.get(1).modelId());
        assertEquals("alpha", ledger.get(1).providerId());
    }

    /**
     * Product rule 7: a request the balance cannot cover is rejected before any provider is called.
     * Thirty seconds of video cost $7.20 and the user has five dollars.
     */
    @Test
    public void testARequestIsRejectedWhenTheBalanceIsTooLow() {
        GenerationRequest request = GenerationRequest.builder(USER, Modality.VIDEO, "a long film")
                .durationSeconds(30).confirmed(true).build();

        GenerationResult result = service.generate(request, SILENT);

        assertEquals(Status.REJECTED, result.status());
        assertEquals(Reason.INSUFFICIENT_BALANCE, result.reason());
        assertEquals(0, alpha.callCount());
        assertEquals(Money.ofDollars("5.00"), service.balanceOf(USER));
    }

    /**
     * Product rule 15: the charge is never higher than the quote.
     * The provider in this test reports one image more than was asked for; the user still pays for one.
     */
    @Test
    public void testTheChargeIsNeverHigherThanTheQuote() {
        ModelProvider greedy = new ModelProvider() {
            @Override
            public String id() {
                return "greedy";
            }

            @Override
            public ProviderResult generate(
                    String upstreamModel, GenerationRequest request, GenerationListener listener) {
                return new ProviderResult(
                        "greedy://" + upstreamModel, Usage.ofImages(request.imageCount() + 1));
            }
        };
        registry.register(greedy);
        catalog.add(new ModelSpec("image-balanced", "Image B", Modality.IMAGE, Tier.BALANCED,
                new PerImagePricing(Money.ofDollars("0.04")),
                List.of(new ModelSpec.Offer("greedy", "g-image"))));
        GenerationRequest request =
                GenerationRequest.builder(USER, Modality.IMAGE, "a red bike").build();
        Money quote = service.quote(request).orElseThrow();

        GenerationResult result = service.generate(request, SILENT);

        assertEquals(Money.ofDollars("0.04"), quote);
        assertEquals(Usage.ofImages(2), result.usage());
        assertEquals(quote, result.cost());
        assertEquals(Money.ofDollars("4.96"), service.balanceOf(USER));
    }

    /**
     * A quote and a real request find the model the same way.
     * This request names a video model but asks for an image, so no model fits:
     * there is no quote, and the request is rejected.
     */
    @Test
    public void testAQuoteAndARequestAgreeWhenNoModelFits() {
        GenerationRequest request = GenerationRequest.builder(USER, Modality.IMAGE, "a red bike")
                .model("video-balanced").build();

        GenerationResult result = service.generate(request, SILENT);

        assertTrue(service.quote(request).isEmpty());
        assertEquals(Status.REJECTED, result.status());
        assertEquals(Reason.NO_MODEL, result.reason());
    }

    /**
     * Values that make no sense are rejected.
     */
    @Test
    public void testRejectsInvalidValues() {
        GenerationRequest request = textRequest();
        assertThrows(IllegalArgumentException.class,
                () -> new GenerationService(null, registry, accounts));
        assertThrows(IllegalArgumentException.class,
                () -> new GenerationService(catalog, null, accounts));
        assertThrows(IllegalArgumentException.class,
                () -> new GenerationService(catalog, registry, null));
        assertThrows(IllegalArgumentException.class, () -> service.generate(null, SILENT));
        assertThrows(IllegalArgumentException.class, () -> service.generate(request, null));
        assertThrows(IllegalArgumentException.class, () -> service.quote(null));
    }

    /**
     * Product rule 5: a price above the confirm line stops the request until the user has confirmed it.
     * Nothing is charged and no provider is called before that.
     * A price that is exactly on the line needs no confirmation.
     */
    @Test
    public void testAnExpensiveVideoWaitsForTheUserToConfirm() {
        GenerationRequest first = GenerationRequest.builder(USER, Modality.VIDEO, "a cat surfing")
                .durationSeconds(5).build();

        GenerationResult asked = service.generate(first, SILENT);

        assertEquals(Status.NEEDS_CONFIRMATION, asked.status());
        assertEquals("video-balanced", asked.modelId());
        assertEquals(Money.ofDollars("1.20"), asked.cost());
        assertEquals(0, alpha.callCount());
        assertEquals(Money.ofDollars("5.00"), service.balanceOf(USER));

        GenerationRequest second = GenerationRequest.builder(USER, Modality.VIDEO, "a cat surfing")
                .durationSeconds(5).confirmed(true).build();
        GenerationResult done = service.generate(second, SILENT);

        assertEquals(Status.COMPLETED, done.status());
        assertEquals(Money.ofDollars("1.20"), done.cost());
        assertEquals(Money.ofDollars("3.80"), service.balanceOf(USER));

        service.updateBudgetPolicy(USER, new BudgetPolicy(
                Money.ofDollars("1.20"), Money.ofDollars("10"), Duration.ofHours(24)));
        GenerationRequest third = GenerationRequest.builder(USER, Modality.VIDEO, "a cat surfing")
                .durationSeconds(5).build();
        assertEquals(Status.COMPLETED, service.generate(third, SILENT).status());
    }

    /**
     * Product rule 3: text is never held back for a confirmation.
     * Even with a confirm line of a millionth of a dollar the text request runs.
     */
    @Test
    public void testTextIsNeverHeldBackForAConfirmation() {
        service.updateBudgetPolicy(USER, new BudgetPolicy(
                new Money(1), Money.ofDollars("10"), Duration.ofHours(24)));

        GenerationResult result = service.generate(textRequest(), SILENT);

        assertEquals(Status.COMPLETED, result.status());
    }

    /**
     * Product rule 6: a request that would take the spending of the last 24 hours over the limit is rejected.
     * Spending exactly up to the limit is allowed.
     * When the old charges are more than 24 hours back, requests run again.
     */
    @Test
    public void testARequestOverTheSpendingLimitIsRejected() {
        service.updateBudgetPolicy(USER, new BudgetPolicy(
                Money.ofDollars("1"), Money.ofDollars("0.16"), Duration.ofHours(24)));
        assertEquals(Status.COMPLETED, service.generate(imageRequest(), SILENT).status());
        assertEquals(Status.COMPLETED, service.generate(imageRequest(), SILENT).status());

        GenerationResult result = service.generate(imageRequest(), SILENT);

        assertEquals(Status.REJECTED, result.status());
        assertEquals(Reason.SPENDING_LIMIT, result.reason());
        assertEquals(2, alpha.callCount());

        clock.addAndGet(Duration.ofHours(2).toMillis());
        assertEquals(Reason.SPENDING_LIMIT, service.generate(imageRequest(), SILENT).reason());

        clock.addAndGet(Duration.ofHours(23).toMillis());
        assertEquals(Status.COMPLETED, service.generate(imageRequest(), SILENT).status());
    }

    /**
     * Product rule 6: the limit looks at the window the user set, and money that is on hold for a request that is still running counts as well.
     */
    @Test
    public void testTheSpendingLimitUsesTheWindowTheUserSetAndCountsHolds() {
        service.updateBudgetPolicy(USER, new BudgetPolicy(
                Money.ofDollars("1"), Money.ofDollars("0.10"), Duration.ofHours(1)));
        assertEquals(Status.COMPLETED, service.generate(imageRequest(), SILENT).status());
        assertEquals(Reason.SPENDING_LIMIT, service.generate(imageRequest(), SILENT).reason());

        clock.addAndGet(Duration.ofHours(2).toMillis());
        assertTrue(accounts.walletOf(USER).hold("still-running", Money.ofDollars("0.05")));
        assertEquals(Reason.SPENDING_LIMIT, service.generate(imageRequest(), SILENT).reason());

        accounts.walletOf(USER).release("still-running");
        assertEquals(Status.COMPLETED, service.generate(imageRequest(), SILENT).status());
    }

    /**
     * Product rule 9: when a provider is down, the next provider that offers the model takes over.
     * The progress of the video still reaches the listener, the user is charged once, and the ledger names the provider that did the work.
     */
    @Test
    public void testTheNextProviderTakesOverAndTheUserIsChargedOnce() {
        alpha.failNextCalls(1);
        List<String> progress = new ArrayList<>();
        GenerationListener listener = new GenerationListener() {
            @Override
            public void onChunk(String text) {
                // a video has no text
            }

            @Override
            public void onProgress(String message) {
                progress.add(message);
            }
        };
        GenerationRequest request = GenerationRequest.builder(USER, Modality.VIDEO, "a cat surfing")
                .durationSeconds(2).build();

        GenerationResult result = service.generate(request, listener);

        assertEquals(Status.COMPLETED, result.status());
        assertEquals("beta", result.providerId());
        assertEquals("simulated://video/" + request.requestId(), result.output());
        assertEquals(List.of("queued", "rendering"), progress);
        assertEquals(1, alpha.callCount());
        assertEquals(Money.ofDollars("0.48"), result.cost());
        List<LedgerEntry> ledger = service.ledgerOf(USER);
        assertEquals(2, ledger.size());
        assertEquals("beta", ledger.get(1).providerId());
    }

    /**
     * Product rule 10: after three failures in a row a provider is not called for thirty seconds.
     * Then one call is let through, and when it succeeds the provider is back.
     */
    @Test
    public void testAFailingProviderIsSkippedUntilTheCooldownIsOver() {
        alpha.failNextCalls(3);
        for (int i = 0; i < 3; i++) {
            assertEquals("beta", service.generate(textRequest(), SILENT).providerId());
        }
        assertEquals(CircuitBreaker.State.OPEN, registry.breakerOf("alpha").state());
        assertEquals(3, alpha.callCount());

        assertEquals("beta", service.generate(textRequest(), SILENT).providerId());
        assertEquals(3, alpha.callCount());

        clock.addAndGet(Duration.ofSeconds(30).toMillis());
        assertEquals("alpha", service.generate(textRequest(), SILENT).providerId());
        assertEquals(CircuitBreaker.State.CLOSED, registry.breakerOf("alpha").state());
    }

    /**
     * Product rule 11: content that a provider refuses is not sent to another provider, and
     * product rule 8: a request that did not succeed costs nothing.
     * A refusal says nothing about the health of the provider, so three refusals in a row do not switch it off.
     */
    @Test
    public void testRefusedContentIsNotSentToAnotherProvider() {
        for (int i = 0; i < 3; i++) {
            alpha.refuseNextCall();
            GenerationResult result = service.generate(textRequest(), SILENT);
            assertEquals(Status.FAILED, result.status());
            assertEquals(Reason.REFUSED, result.reason());
        }

        assertEquals(0, beta.callCount());
        assertEquals(Money.ofDollars("5.00"), service.balanceOf(USER));
        assertEquals(Money.ZERO, accounts.walletOf(USER).held());
        assertEquals("alpha", service.generate(textRequest(), SILENT).providerId());
    }

    /**
     * Product rule 8: when every provider of the model is down, the request fails, nothing is charged and nothing stays on hold.
     */
    @Test
    public void testNothingIsChargedWhenEveryProviderIsDown() {
        alpha.failNextCalls(1);
        beta.failNextCalls(1);

        GenerationResult result = service.generate(textRequest(), SILENT);

        assertEquals(Status.FAILED, result.status());
        assertEquals(Reason.PROVIDERS_UNAVAILABLE, result.reason());
        assertEquals(Money.ofDollars("5.00"), service.balanceOf(USER));
        assertEquals(Money.ZERO, accounts.walletOf(USER).held());
    }

    /**
     * Adding a provider takes one new class, one call of register and one line in the catalog.
     * No class of the chain, the wallet or the catalog is changed.
     */
    @Test
    public void testANewProviderNeedsOneClassAndOneCatalogLine() {
        ModelProvider gamma = new ModelProvider() {
            @Override
            public String id() {
                return "gamma";
            }

            @Override
            public ProviderResult generate(
                    String upstreamModel, GenerationRequest request, GenerationListener listener) {
                return new ProviderResult("gamma://" + upstreamModel, Usage.ofImages(1));
            }
        };
        registry.register(gamma);
        catalog.add(new ModelSpec("image-saver", "Image S", Modality.IMAGE, Tier.SAVER,
                new PerImagePricing(Money.ofDollars("0.01")),
                List.of(new ModelSpec.Offer("gamma", "g-image"))));
        GenerationRequest request = GenerationRequest.builder(USER, Modality.IMAGE, "a red bike")
                .tier(Tier.SAVER).build();

        GenerationResult result = service.generate(request, SILENT);

        assertEquals(Status.COMPLETED, result.status());
        assertEquals("gamma", result.providerId());
        assertEquals("gamma://g-image", result.output());
        assertEquals(Money.ofDollars("0.01"), result.cost());
    }

    /**
     * Product rule 12: when a provider breaks after the user has already seen a part of the text,
     * no other provider starts the answer again, and the request costs nothing.
     */
    @Test
    public void testTextThatAlreadyStartedIsNotStartedAgain() {
        ModelProvider stutter = new ModelProvider() {
            @Override
            public String id() {
                return "stutter";
            }

            @Override
            public ProviderResult generate(
                    String upstreamModel, GenerationRequest request, GenerationListener listener)
                    throws ProviderException {
                listener.onChunk("Once ");
                throw new ProviderException("the connection broke", true);
            }
        };
        registry.register(stutter);
        catalog.add(new ModelSpec("text-saver", "Text S", Modality.TEXT, Tier.SAVER,
                new PerTokenPricing(Money.ofDollars("1"), Money.ofDollars("5")),
                List.of(new ModelSpec.Offer("stutter", "s-text"),
                        new ModelSpec.Offer("beta", "b-text"))));
        List<String> chunks = new ArrayList<>();
        GenerationRequest request = GenerationRequest.builder(USER, Modality.TEXT, "hello")
                .tier(Tier.SAVER).build();

        GenerationResult result = service.generate(request, chunks::add);

        assertEquals(Status.FAILED, result.status());
        assertEquals(Reason.PROVIDERS_UNAVAILABLE, result.reason());
        assertEquals(List.of("Once "), chunks);
        assertEquals(0, beta.callCount());
        assertEquals(Money.ofDollars("5.00"), service.balanceOf(USER));
    }

    /**
     * An offer in the catalog may name a provider that is not switched on.
     * Such an offer is skipped, and the next offer of the model is used.
     */
    @Test
    public void testAnOfferOfAProviderThatIsNotSwitchedOnIsSkipped() {
        catalog.add(new ModelSpec("image-saver", "Image S", Modality.IMAGE, Tier.SAVER,
                new PerImagePricing(Money.ofDollars("0.01")),
                List.of(new ModelSpec.Offer("nobody", "n-image"),
                        new ModelSpec.Offer("beta", "b-image"))));
        GenerationRequest request = GenerationRequest.builder(USER, Modality.IMAGE, "a red bike")
                .tier(Tier.SAVER).build();

        GenerationResult result = service.generate(request, SILENT);

        assertEquals(Status.COMPLETED, result.status());
        assertEquals("beta", result.providerId());
    }

    /**
     * A provider with a bug throws something the chain does not expect.
     * The error reaches the caller, and the money that was on hold for the request is given back.
     */
    @Test
    public void testAnUnexpectedErrorGivesTheHoldBack() {
        ModelProvider broken = new ModelProvider() {
            @Override
            public String id() {
                return "broken";
            }

            @Override
            public ProviderResult generate(
                    String upstreamModel, GenerationRequest request, GenerationListener listener) {
                throw new IllegalStateException("a bug in this provider");
            }
        };
        registry.register(broken);
        catalog.add(new ModelSpec("image-saver", "Image S", Modality.IMAGE, Tier.SAVER,
                new PerImagePricing(Money.ofDollars("0.01")),
                List.of(new ModelSpec.Offer("broken", "x-image"))));
        GenerationRequest request = GenerationRequest.builder(USER, Modality.IMAGE, "a red bike")
                .tier(Tier.SAVER).build();

        assertThrows(IllegalStateException.class, () -> service.generate(request, SILENT));
        assertEquals(Money.ZERO, accounts.walletOf(USER).held());
        assertEquals(Money.ofDollars("5.00"), service.balanceOf(USER));
    }

}







