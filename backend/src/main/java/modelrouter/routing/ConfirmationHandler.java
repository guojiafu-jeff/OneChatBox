/**
 * File Name: ConfirmationHandler.java
 * Description: The link of the chain that makes the user confirm an expensive request first.
 */

package modelrouter.routing;

import modelrouter.core.GenerationResult;
import modelrouter.wallet.Accounts;
import modelrouter.wallet.BudgetPolicy;

/**
 * The link that asks before an expensive request runs.
 * Chain of Responsibility pattern: a ConcreteHandler.
 * It stops the chain until the user has seen the price and sent the request again as confirmed.
 */
public final class ConfirmationHandler extends RoutingHandler {

    private final Accounts accounts;

    /**
     * Create the link.
     *
     * @param accounts the budget policies of the users
     */
    public ConfirmationHandler(Accounts accounts) {
        this.accounts = accounts;
    }

    /**
     * Stop a request that costs more than the user's confirm line and is not confirmed yet.
     * Product rule 5: only a price above the confirm line needs a confirmation.
     *
     * @param context the request, the chosen model and the estimate
     * @return a result that carries the price to confirm, or the result of the rest of the chain
     */
    @Override
    public GenerationResult handle(RoutingContext context) {
        BudgetPolicy policy = accounts.policyOf(context.request().userId());
        boolean expensive = context.estimate().isMoreThan(policy.confirmAbove());
        if (expensive && !context.request().confirmed()) {
            return GenerationResult.needsConfirmation(context.model().id(), context.estimate());
        }
        return passOn(context);
    }

}








