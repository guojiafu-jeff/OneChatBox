/**
 * File Name: PolicyStore.java
 * Description: Where the spending rules of the users are kept. Its users do not know how.
 */

package modelrouter.wallet;

import java.util.Optional;

/**
 * The place where the spending rules of the users are kept.
 * Repository pattern: a second Repository, next to {@link Ledger}.
 * To the code that uses it, it looks like a list of rules by user id; whether they live in
 * memory or in a database is hidden behind it.
 */
public interface PolicyStore {

    /**
     * Keep the rules of a user. They take the place of the rules kept for this user before.
     *
     * @param userId the user the rules belong to
     * @param policy the rules to keep
     */
    void save(String userId, BudgetPolicy policy);

    /**
     * Find the rules of a user.
     *
     * @param userId the user to look for
     * @return the rukes that were kept for the user, or nothing if there are none
     */
    Optional<BudgetPolicy> policyOf(String userId);

}



