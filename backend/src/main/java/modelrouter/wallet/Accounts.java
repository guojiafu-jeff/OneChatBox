/**
 * File Name: Accounts.java
 * Description: Finds the wallet and the spending rules of a user.
 */

package modelrouter.wallet;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * The account of all users: one wallet and one set of spending rules for each user id.
 * Users are kept apart, nothing one user does changes the wallet or the rules of another.
 * The entries of the wallets are kept in the ledger and the rules in the policy store. Whether
 * they are still there after a restart depends on the two stores this class is given.
 */
public final class Accounts {

    private final Ledger ledger;
    private final PolicyStore policies;
    private final LongSupplier clock;
    private final Map<String, Wallet> wallets = new HashMap<>();

    /**
     * Create accounts that keep the spending rules in memory.
     * The ledger and the clock are handed in from outside, so that a test can use a ledger in
     * memory and a clock it moves by hand.
     *
     * @param ledger where the entries of every user are kept
     * @param clock gives the current time in milliseconds
     * @throws IllegalArgumentException if the ledger or clock is missing
     */
    public Accounts(Ledger ledger, LongSupplier clock) {
        this(ledger, new InMemoryPolicyStore(), clock);
    }

    /**
     * Create accounts on a ledger and a policy store.
     *
     * @param ledger where the entries of every user are kept
     * @param policies where the spending rules of every user are kept
     * @param clock gives the current time in milliseconds
     * @throws IllegalArgumentException if the ledger, the policy store or the clock is missing
     */
    public Accounts(Ledger ledger, PolicyStore policies, LongSupplier clock) {
        if (ledger == null || policies == null || clock == null) {
            throw new IllegalArgumentException("a ledger, a policy store and a clock are required");
        }
        this.ledger = ledger;
        this.policies = policies;
        this.clock = clock;
    }

    /**
     * Find the wallet of a user.
     * The wallet is created the first time the user is seen, and the same wallet is returned
     * every time after that.
     *
     * @param userId the user to look for
     * @return the user's wallet
     * @throws IllegalArgumentException if the user id is missing or blank
     */
    public synchronized Wallet walletOf(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("userId is required");
        }
        return wallets.computeIfAbsent(userId, id -> new Wallet(id, ledger, clock));
    }

    /**
     * Find the spending rules of a user.
     *
     * @param userId the user to look for
     * @return the user's rules, or the default rules if the user has not changed them
     */
    public synchronized BudgetPolicy policyOf(String userId) {
        return policies.policyOf(userId).orElse(BudgetPolicy.DEFAULT);
    }

    /**
     * Replace the spending rules of a user.
     * The next request of the user follows the new rules.
     *
     * @param userId the user whose rules change
     * @param policy the new rules
     * @throws IllegalArgumentException if the rules are missing
     */
    public synchronized void updatePolicy(String userId, BudgetPolicy policy) {
        if (policy == null) {
            throw new IllegalArgumentException("policy is required");
        }
        policies.save(userId, policy);
    }


}










