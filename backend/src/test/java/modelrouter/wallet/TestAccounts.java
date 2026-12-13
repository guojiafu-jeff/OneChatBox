/**
 * File Name: TestAccounts.java
 * Description: Unit tests of Accounts and BudgetPolicy: one wallet and one set of rules per user.
 */

package modelrouter.wallet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.time.Duration;
import modelrouter.core.Money;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests of the accounts: every user has a wallet and spending rules of their own.
 */
public class TestAccounts {

    private static final String USER = "jeff";
    private static final String OTHER_USER = "amy";

    private Accounts accounts;

    /**
     * Before every test: accounts on an empty ledger. Time plays no part in these tests, so the clock always answers zero.
     */
    @Before
    public void setUp() {
        accounts = new Accounts(new InMemoryLedger(), () -> 0L);
    }

    /**
     * A user always gets the same wallet, and the money of one user is not the money of another, although both are written to the same ledger.
     */
    @Test
    public void testEveryUserHasOneWalletOfTheirOwn() {
        accounts.walletOf(USER).topUp(Money.ofDollars("5.00"));

        assertSame(accounts.walletOf(USER), accounts.walletOf(USER));
        assertEquals(Money.ofDollars("5.00"), accounts.walletOf(USER).balance());
        assertEquals(Money.ZERO, accounts.walletOf(OTHER_USER).balance());
        assertTrue(accounts.walletOf(OTHER_USER).entries().isEmpty());
    }

    /**
     * A user starts with the default rules. Replacing them changes the rules of that user only.
     */
    @Test
    public void testPolicyStartsAtTheDefaultAndCanBeReplaced() {
        assertEquals(Money.ofDollars("1.00"), accounts.policyOf(USER).confirmAbove());
        assertEquals(Money.ofDollars("10.00"), accounts.policyOf(USER).spendingLimit());
        assertEquals(Duration.ofHours(24), accounts.policyOf(USER).limitWindow());

        BudgetPolicy strict = new BudgetPolicy(
                Money.ofDollars("0.50"), Money.ofDollars("2.00"), Duration.ofDays(7));
        accounts.updatePolicy(USER, strict);

        assertEquals(strict, accounts.policyOf(USER));
        assertEquals(BudgetPolicy.DEFAULT, accounts.policyOf(OTHER_USER));
    }

    /**
     * Values that make no sense are rejected when the rules or the accounts are created or used.
     */
    @Test
    public void testRejectsInvalidValues() {
        Money dollar = Money.ofDollars("1.00");
        Duration day = Duration.ofHours(24);

        assertThrows(IllegalArgumentException.class,
                () -> new BudgetPolicy(dollar, dollar, Duration.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> new BudgetPolicy(new Money(-1), dollar, day));
        assertThrows(IllegalArgumentException.class,
                () -> new BudgetPolicy(dollar, null, day));
        assertThrows(IllegalArgumentException.class, () -> accounts.updatePolicy(USER, null));
        assertThrows(IllegalArgumentException.class, () -> accounts.walletOf(" "));
        assertThrows(IllegalArgumentException.class, () -> new Accounts(null, () -> 0L));
        assertThrows(IllegalArgumentException.class,
                () -> new Accounts(new InMemoryLedger(), null, () -> 0L));
    }

    /**
     * The rules are kept in the policy store, not in the accounts.
     * Accounts created later on the same store find the rules that were saved before, the way
     * the program does after a restart when the store is a database.
     */
    @Test
    public void testRulesAreKeptInThePolicyStore() {
        PolicyStore store = new InMemoryPolicyStore();
        BudgetPolicy strict = new BudgetPolicy(
                Money.ofDollars("0.50"), Money.ofDollars("2.00"), Duration.ofDays(7));
        new Accounts(new InMemoryLedger(), store, () -> 0L).updatePolicy(USER, strict);

        Accounts later = new Accounts(new InMemoryLedger(), store, () -> 0L);

        assertEquals(strict, later.policyOf(USER));
        assertEquals(BudgetPolicy.DEFAULT, later.policyOf(OTHER_USER));
    }

}
