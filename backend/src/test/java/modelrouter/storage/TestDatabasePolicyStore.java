/**
 * File Name: TestDatabasePolicyStore.java
 * Description: Tests of the spending rules in the database: saved, replaced, kept over a restart.
 */

package modelrouter.storage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import modelrouter.core.Money;
import modelrouter.wallet.Accounts;
import modelrouter.wallet.BudgetPolicy;
import modelrouter.wallet.PolicyStore;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Tests of DatabasePolicyStore. Every test gets a database file of its own.
 */
public class TestDatabasePolicyStore {

    private static final String USER = "jeff";
    private static final String OTHER_USER = "amy";
    private static final BudgetPolicy STRICT = new BudgetPolicy(
            Money.ofDollars("0.50"), Money.ofDollars("2.00"), Duration.ofDays(7));

    /** A folder of its own for every test. */
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private Path file;
    private PolicyStore store;

    /**
     * Before every test: a store on a database file that does not exist yet.
     */
    @Before
    public void setUp() {
        file = temporary.getRoot().toPath().resolve("test.db");
        store = new DatabasePolicyStore(new Database(file));
    }

    /**
     * Rules come back equal to what was saved. A user without saved rules has none.
     */
    @Test
    public void testRulesComeBackEqual() {
        store.save(USER, STRICT);

        assertEquals(Optional.of(STRICT), store.policyOf(USER));
        assertTrue(store.policyOf(OTHER_USER).isEmpty());
    }

    /**
     * Saving again replaces the rules of the user. The table keeps one row for each user.
     */
    @Test
    public void testSavingAgainReplacesTheRules() {
        BudgetPolicy relaxed = new BudgetPolicy(
                Money.ofDollars("3.00"), Money.ofDollars("50.00"), Duration.ofHours(24));
        store.save(USER, STRICT);
        store.save(USER, relaxed);

        assertEquals(Optional.of(relaxed), store.policyOf(USER));
    }

    /**
     * Accounts built after a restart find the rules a user saved before it. A user who never
     * changed anything still gets the default rules. A missing database is refused.
     */
    @Test
    public void testRulesAreStillThereAfterARestart() {
        Database database = new Database(file);
        new Accounts(new DatabaseLedger(database), store, () -> 0L).updatePolicy(USER, STRICT);

        Database restarted = new Database(file);
        Accounts after = new Accounts(new DatabaseLedger(restarted),
                new DatabasePolicyStore(restarted), () -> 0L);

        assertEquals(STRICT, after.policyOf(USER));
        assertEquals(BudgetPolicy.DEFAULT, after.policyOf(OTHER_USER));
        assertThrows(IllegalArgumentException.class, () -> new DatabasePolicyStore(null));
    }

}









