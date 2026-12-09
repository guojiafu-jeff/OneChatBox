/**
 * File Name: BudgetPolicy.java
 * Description: One user's spending rules: the confirm line and the spending limit.
 */

package modelrouter.wallet;

import java.time.Duration;
import modelrouter.core.Money;

/**
 * One user's spending rules.
 * The user can change all three values in the settings.
 * A request priced above the confirm line needs a yes from the user.
 * The money spent within any period as long as the limit window never goes above the spending limit.
 *
 * @param confirmAbove the confirm line: a request priced above it must be confirmed
 * @param spendingLimit the most the user wants to spend within one limit window
 * @param limitWindow how far back the spending limit looks, for example 24 hours
 */
public record BudgetPolicy(Money confirmAbove, Money spendingLimit, Duration limitWindow) {

    /** The rules of a user who has not charged any setting. */
    public static final BudgetPolicy DEFAULT = new BudgetPolicy(Money.ofDollars("1.00"), Money.ofDollars("10.00"), Duration.ofHours(24));

    /**
     * Check the three values.
     *
     * @throws IllegalArgumentException if a value is missing, an amount is negative or the window is not longer than zero
     */
    public BudgetPolicy {       // compact constructor
        if (confirmAbove == null || spendingLimit == null || limitWindow == null) {
            throw new IllegalArgumentException("all three values are required");
        }
        if (Money.ZERO.isMoreThan(confirmAbove) || Money.ZERO.isMoreThan(spendingLimit)) {
            throw new IllegalArgumentException("an amount cannot be negative");
        }
        if (limitWindow.isZero() || limitWindow.isNegative()) {
            throw new IllegalArgumentException("limitWindow must be longer than zero");
        }
    }

}



