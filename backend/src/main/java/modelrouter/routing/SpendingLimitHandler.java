/**
 * File Name: SpendingLimitHandler.java
 * Description: The link of the chain that enforces the spending limit the user set.
 */

package modelrouter.routing;

import modelrouter.core.GenerationResult;
import modelrouter.core.Money;
import modelrouter.wallet.Accounts;
import modelrouter.wallet.BudgetPolicy;
import modelrouter.wallet.Wallet;

/**
 * The link that keeps the spending under the user's limit.
 * Chain of Responsibility pattern: a ConcreteHandler.
 * It stops the chain when this request would take the user over the limit.
 */
public final class SpendingLimitHandler extends RoutingHandler {

    private final Accounts accounts;

    /**
     * Create the link.
     *
     * @param accounts the wallets and the budget policies of the users
     */
    public SpendingLimitHandler(Accounts accounts) {
        this.accounts = accounts;
    }

    /**
     * Reject a request that would take the user over the spending limit.
     * Product rule 6: what was charged within the user's window, plus what is on hold right now, plus the estimate of this request may not be more than the limit.
     *
     * @param context the request and the estimate
     * @return a rejection if the limit would be passed, otherwise the result of the rest of the chain
     */
    @Override
    public GenerationResult handle(RoutingContext context) {
        String userId = context.request().userId();
        BudgetPolicy policy = accounts.policyOf(userId);
        Wallet wallet = accounts.walletOf(userId);
        Money committed = wallet.spentWithin(policy.limitWindow()).plus(wallet.held());
        if (committed.plus(context.estimate()).isMoreThan(policy.spendingLimit())) {
            return GenerationResult.rejected(GenerationResult.Reason.SPENDING_LIMIT);
        }
        return passOn(context);
    }

}






