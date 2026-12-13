/**
 * File Name: TestDatabaseLedger.java
 * Description: Tests of the ledger in the database: what is saved comes back, also after a restart.
 */

package modelrouter.storage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import modelrouter.core.Money;
import modelrouter.wallet.Accounts;
import modelrouter.wallet.Ledger;
import modelrouter.wallet.LedgerEntry;
import modelrouter.wallet.Wallet;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Tests of DatabaseLedger.
 * Every test gets a database file of its own, in a temporary folder that JUnit removes after
 * the test. A "restart" is a second Database object on the same file: it knows nothing that the
 * first one had in memory.
 */
public class TestDatabaseLedger {

    private static final String USER = "jeff";
    private static final String OTHER_USER = "amy";
    private static final long START = 1_000_000L;

    /** A folder of its own for every test. */
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private Path file;
    private Ledger ledger;

    /**
     * Before every test: a ledger on a database file that does not exist yet, in a folder that
     * does not exist yet. The database has to create both.
     */
    @Before
    public void setUp() {
        file = temporary.getRoot().toPath().resolve("data").resolve("test.db");
        ledger = new DatabaseLedger(new Database(file));
    }

    /**
     * Entries come back equal to what was saved, in the order they were saved. The fields that
     * a top-up leaves empty come back empty. Every user gets only their own entries.
     */
    @Test
    public void testEntriesComeBackEqualAndInTheOrderTheyWereSaved() {
        LedgerEntry topUp = new LedgerEntry(START, USER, LedgerEntry.Type.TOP_UP,
                Money.ofDollars("5.00"), null, null, null);
        LedgerEntry charge = new LedgerEntry(START + 1, USER, LedgerEntry.Type.CHARGE,
                Money.ofDollars("0.08"), "r1", "image-best", "alpha");
        LedgerEntry ofOther = new LedgerEntry(START + 2, OTHER_USER, LedgerEntry.Type.TOP_UP,
                Money.ofDollars("1.00"), null, null, null);
        ledger.save(topUp);
        ledger.save(ofOther);
        ledger.save(charge);

        assertEquals(List.of(topUp, charge), ledger.entriesOf(USER));
        assertEquals(List.of(ofOther), ledger.entriesOf(OTHER_USER));
        assertTrue(ledger.entriesOf("nobody").isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> ledger.entriesOf(USER).clear());
    }

    /**
     * The point of the database: a wallet built after a restart has the balance, the entries and
     * the spending of the wallet before it.
     */
    @Test
    public void testAWalletKeepsItsMoneyAcrossARestart() {
        Wallet before = new Accounts(ledger, () -> START).walletOf(USER);
        before.topUp(Money.ofDollars("5.00"));
        before.hold("r1", Money.ofDollars("0.08"));
        before.settle("r1", Money.ofDollars("0.08"), "image-best", "alpha");

        Ledger restarted = new DatabaseLedger(new Database(file));
        Wallet after = new Accounts(restarted, () -> START).walletOf(USER);

        assertEquals(Money.ofDollars("4.92"), after.balance());
        assertEquals(Money.ofDollars("0.08"), after.spentWithin(Duration.ofHours(24)));
        assertEquals(before.entries(), after.entries());
    }

    /**
     * A user id is only ever a value. Text that looks like a piece of SQL is stored and looked
     * up like any other id, and it does not reach the rows of another user.
     */
    @Test
    public void testAUserIdThatLooksLikeSqlIsOnlyAValue() {
        String odd = "x' OR '1'='1";
        ledger.save(new LedgerEntry(START, USER, LedgerEntry.Type.TOP_UP,
                Money.ofDollars("5.00"), null, null, null));
        ledger.save(new LedgerEntry(START, odd, LedgerEntry.Type.TOP_UP,
                Money.ofDollars("1.00"), null, null, null));

        assertEquals(1, ledger.entriesOf(odd).size());
        assertEquals(odd, ledger.entriesOf(odd).get(0).userId());
        assertEquals(1, ledger.entriesOf(USER).size());
    }

    /**
     * A file that is not a database is reported as a StorageException, with the driver's own
     * exception as the cause. Missing values are refused.
     *
     * @throws IOException if the file for the test cannot be written
     */
    @Test
    public void testAFileThatIsNotADatabaseIsReported() throws IOException {
        Path notADatabase = temporary.newFile("notes.txt").toPath();
        Files.writeString(notADatabase, "this is a text file, not a database, whatever its name");

        StorageException failure = assertThrows(StorageException.class,
                () -> new DatabaseLedger(new Database(notADatabase)));

        assertTrue(failure.getCause() instanceof java.sql.SQLException);
        assertThrows(IllegalArgumentException.class, () -> new Database(null));
        assertThrows(IllegalArgumentException.class, () -> new DatabaseLedger(null));
    }

}
