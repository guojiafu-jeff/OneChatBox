/**
 * File Name: InMemoryPolicyStore.java
 * Description: A policy store that keeps the rules in memory.
 */

package modelrouter.wallet;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * A policy store that keeps the rules in a map in memory.
 * They are gone when the program stops.
 * Repository pattern: one concrete implementation of the Repository.
 */
public final class InMemoryPolicyStore implements PolicyStore {

    private final Map<String, BudgetPolicy> policies = new HashMap<>();

    /**
     * Keep the rules of a user, in place of the ones kept before.
     *
     * @param userId the user the rules belong to
     * @param policy the rules to keep
     */
    @Override
    public synchronized void save(String userId, BudgetPolicy policy) {
        policies.put(userId, policy);
    }

    /**
     * Find the rules of a user.
     *
     * @param userId the user to look for
     * @return the rules that were kept for the user, or nothing if there are none
     */
    @Override
    public synchronized Optional<BudgetPolicy> policyOf(String userId) {
        return Optional.ofNullable(policies.get(userId));
    }

}




