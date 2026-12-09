/**
 * File Name: BillingHandler.java
 * Description: The link of the chain that holds the money before the call and charges after it.
 */

package modelrouter.routing;

import modelrouter.core.GenerationRequest;
import modelrouter.core.GenerationResult;
import modelrouter.core.Money;
import modelrouter.wallet.Accounts;
import modelrouter.wallet.Wallet;

/**
 * The link that takes care of the money.
 * Chain of Responsibility pattern: a ConcreteHandler.
 * It is the only link that works both before and after the rest of the chain:
 * it holds the estimate first, and when the result comes back it charges the real cost or gives the hold back.
 */
public final class BillingHandler extends RoutingHandler {

    private final Accounts accounts;

    /**
     * Create the link.
     *
     * @param accounts the wallets of the users
     */
    public BillingHandler(Accounts accounts) {
        this.accounts = accounts;
    }

    /**
     * Hold the estimate, let the rest of the chain run, then charge or give the hold back.
     * Product rule 7: a request that cannot be held is rejected.
     * Product rule 8: only a completed request is charged.
     * Product rule 15: the charge is never higher than the amount that was held.
     *
     * @param context the request, the chosen model and the estimate
     * @return a rejection if the balance is too low; otherwise the result of the rest of the chain, with the real cost filled in if the request was completed
     */
    @Override
    public GenerationResult handle(RoutingContext context) {
        GenerationRequest request = context.request();
        Wallet wallet = accounts.walletOf(request.userId());
        if (!wallet.hold(request.requestId(), context.estimate())) {
            return GenerationResult.rejected(GenerationResult.Reason.INSUFFICIENT_BALANCE);
        }
        GenerationResult result;
        try {
            result = passOn(context);
        } catch (RuntimeException e) {
            wallet.release(request.requestId());
            throw e;
        }
        if (result.status() != GenerationResult.Status.COMPLETED) {
            wallet.release(request.requestId());
            return result;
        }
        Money cost = context.model().pricing().actual(result.usage());
        if (cost.isMoreThan(context.estimate())) {
            cost = context.estimate();
        }
        wallet.settle(request.requestId(), cost, result.modelId(), result.providerId());
        return result.withCost(cost);
    }

}











