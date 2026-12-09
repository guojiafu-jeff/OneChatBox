/**
 * File Name: GenerationService.java
 * Description: The single entry to the backend, and the place where the chains are assembled.
 */

package modelrouter;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import modelrouter.catalog.ModelCatalog;
import modelrouter.catalog.ModelSpec;
import modelrouter.core.GenerationListener;
import modelrouter.core.GenerationRequest;
import modelrouter.core.GenerationResult;
import modelrouter.core.Modality;
import modelrouter.core.Money;
import modelrouter.provider.ProviderRegistry;
import modelrouter.routing.BillingHandler;
import modelrouter.routing.ConfirmationHandler;
import modelrouter.routing.EstimateHandler;
import modelrouter.routing.ModelSelectionHandler;
import modelrouter.routing.ProviderHandler;
import modelrouter.routing.RoutingContext;
import modelrouter.routing.RoutingHandler;
import modelrouter.routing.SpendingLimitHandler;
import modelrouter.wallet.Accounts;
import modelrouter.wallet.BudgetPolicy;
import modelrouter.wallet.LedgerEntry;

/**
 * The only class a user interface or a test needs to know.
 * Facade pattern: this class is the Facade in front of the five packages.
 * Chain of Responsibility pattern: this class is the Client.
 * It links the handlers into one chain for every kind of content and gives every request to the first handler of its chain.
 */
public final class GenerationService {

    private final ModelCatalog catalog;
    private final ProviderRegistry providers;
    private final Accounts accounts;
    private final Map<Modality, RoutingHandler> chains = new EnumMap<>(Modality.class);

    /**
     * Create the service and build one chain for every kind of content.
     *
     * @param catalog the models a request can get
     * @param providers the providers that are switched on
     * @param accounts the wallets and the budget policies of the users
     * @throws IllegalArgumentException if one of the three is missing
     */
    public GenerationService(ModelCatalog catalog, ProviderRegistry providers, Accounts accounts) {
        if (catalog == null || providers == null || accounts == null) {
            throw new IllegalArgumentException("a catalog, providers and accounts are required");
        }
        this.catalog = catalog;
        this.providers = providers;
        this.accounts = accounts;
        for (Modality modality : Modality.values()) {
            chains.put(modality, buildChain(modality));
        }
    }

    /**
     * Link the handlers of one chain, in the order a request passes them.
     * Every chain gets handler objects of its own, because a handler remembers its next link.
     *
     * @param modality the kind of content the chain is for
     * @return the first handler of the chain
     */
    private RoutingHandler buildChain(Modality modality) {
        RoutingHandler first = new ModelSelectionHandler(catalog);
        RoutingHandler last = first.linkTo(new EstimateHandler());
        if (modality != Modality.TEXT) {
            last = last.linkTo(new ConfirmationHandler(accounts));
        }
        last.linkTo(new SpendingLimitHandler(accounts)).linkTo(new BillingHandler(accounts)).linkTo(new ProviderHandler(providers));
        return first;
    }

    /**
     * Run one request through the chain of its kind of content.
     *
     * @param request what the user asked for
     * @param listener receives partial text and progress while the request is running
     * @return what happened: completed, needs confirmation, rejected or failed
     * @throws IllegalArgumentException if the request or the listener is missing
     */
    public GenerationResult generate(GenerationRequest request, GenerationListener listener) {
        RoutingContext context = new RoutingContext(request, listener);
        return chains.get(request.modality()).handle(context);
    }

    /**
     * Tell the most a request would cost, without running it.
     * The model is found the way the chain finds it, so a quote and a real request agree.
     *
     * @param request the request to price
     * @return the estimate, or empty if no model fits the request
     * @throws IllegalArgumentException if the request is missing
     */
    public Optional<Money> quote(GenerationRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request is required");
        }
        return catalog.modelFor(request).map(model -> model.pricing().estimate(request));
    }

    /**
     * Add money to the wallet of a user.
     *
     * @param userId who gets the money
     * @param amount how much to add
     */
    public void topUp(String userId, Money amount) {
        accounts.walletOf(userId).topUp(amount);
    }

    /**
     * Tell how much money a user has.
     *
     * @param userId whose wallet to look at
     * @return the balance
     */
    public Money balanceOf(String userId) {
        return accounts.walletOf(userId).balance();
    }

    /**
     * List the top-ups and charges of a user, oldest first.
     *
     * @param userId whose ledger entries to list
     * @return the entries
     */
    public List<LedgerEntry> ledgerOf(String userId) {
        return accounts.walletOf(userId).entries();
    }

    /**
     * Give the budget policy of a user: the confirm line, the spending limit and its window.
     *
     * @param userId whose policy to give
     * @return the policy the user set, or the default policy
     */
    public BudgetPolicy budgetPolicyOf(String userId) {
        return accounts.policyOf(userId);
    }

    /**
     * Replace the budget policy of a user. The next request already uses the new policy.
     *
     * @param userId whose policy to replace
     * @param policy the new confirm line, spending limit and window
     */
    public void updateBudgetPolicy(String userId, BudgetPolicy policy) {
        accounts.updatePolicy(userId, policy);
    }

    /**
     * List every model of the catalog.
     *
     * @return the models, in the order they were added
     */
    public List<ModelSpec> models() {
        return catalog.all();
    }

}











