/**
 * File Name: TestWallet.java
 * Description: Unit tests of Wallet: top-up, hold, settle, release and what reaches the ledger.
 */

package modelrouter.wallet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import modelrouter.core.Money;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests of the wallet and of the ledger behind it (Repository pattern).
 */
public class TestWallet {

    private static final String USER = "jeff";
    private static final long START = 1_000_000L;

    private AtomicLong clock;
    private Ledger ledger;
    private Wallet wallet;

    /**
     * Before every test: a clock the test can move, an empty ledger, and a wallet with five dollars in it. The top-up is the first entry of the ledger.
     */
    @Before
    public void setUp() {
        clock = new AtomicLong(START);
        ledger = new InMemoryLedger();
        wallet = new Accounts(ledger, clock::get).walletOf(USER);
        wallet.topUp(Money.ofDollars("5.00"));
    }

    /**
     * Hold and then settle the same amount, the way a completed request does.
     *
     * @param requestId the request to charge
     * @param dollars the cost in dollars, for example "0.08"
     */
    private void charge(String requestId, String dollars) {
        Money cost = Money.ofDollars(dollars);
        wallet.hold(requestId, cost);
        wallet.settle(requestId, cost, "image-best", "alpha");
    }

    /**
     * A top-up raises the balance and is written to the ledger with the time it was made.
     * The list of entries the wallet hands out is a copy that cannot be modified.
     */
    @Test
    public void testTopUpRaisesTheBalanceAndIsWrittenToTheLedger() {
        clock.addAndGet(500);
        wallet.topUp(Money.ofDollars("2.50"));

        assertEquals(Money.ofDollars("7.50"), wallet.balance());
        assertEquals(2, wallet.entries().size());
        assertEquals(
                new LedgerEntry(START + 500, USER, LedgerEntry.Type.TOP_UP,
                        Money.ofDollars("2.50"), null, null, null),
                wallet.entries().get(1));
        assertThrows(UnsupportedOperationException.class, () -> wallet.entries().clear());
    }

    /**
     * Money on hold stays in the balance but can no longer be spent, and a hold is not written to the ledger.
     */
    @Test
    public void testHoldSetsMoneyAsideWithoutTakingIt() {
        assertTrue(wallet.hold("r1", Money.ofDollars("1.20")));

        assertEquals(Money.ofDollars("5.00"), wallet.balance());
        assertEquals(Money.ofDollars("1.20"), wallet.held());
        assertEquals(Money.ofDollars("3.80"), wallet.available());
        assertEquals(1, wallet.entries().size());
    }

    /**
     * Product rule 7: a hold is refused when the money that is still available cannot cover it.
     * So two requests that run at the same time cannot spend the same dollars.
     */
    @Test
    public void testHoldIsRefusedWhenTooLittleIsAvailable() {
        assertTrue(wallet.hold("r1", Money.ofDollars("3.00")));

        assertFalse(wallet.hold("r2", Money.ofDollars("2.50")));

        assertEquals(Money.ofDollars("3.00"), wallet.held());
        assertTrue(wallet.hold("r3", Money.ofDollars("2.00")));
    }

    /**
     * Settling ends the hold, takes the real cost from the balance and writes one charge.
     */
    @Test
    public void testSettleChargesTheRealCost() {
        wallet.hold("r1", Money.ofDollars("0.015066"));

        wallet.settle("r1", Money.ofDollars("0.0081"), "text-balanced", "alpha");

        assertEquals(Money.ofDollars("4.9919"), wallet.balance());
        assertEquals(Money.ZERO, wallet.held());
        assertEquals(
                new LedgerEntry(START, USER, LedgerEntry.Type.CHARGE,
                        Money.ofDollars("0.0081"), "r1", "text-balanced", "alpha"),
                wallet.entries().get(1));
    }

    /**
     * Product rule 8: releasing ends the hold and charges nothing.
     * Releasing again, or releasing a request that never had a hold, changes nothing.
     */
    @Test
    public void testReleaseGivesTheMoneyBack() {
        wallet.hold("r1", Money.ofDollars("1.20"));

        wallet.release("r1");
        wallet.release("r1");
        wallet.release("no-such-request");

        assertEquals(Money.ofDollars("5.00"), wallet.available());
        assertEquals(1, wallet.entries().size());
    }

    /**
     * Product rule 15: the wallet refuses to charge a request that has no hold, and to charge more than was held.
     * A refused charge changes nothing.
     */
    @Test
    public void testChargeNeverExceedsTheHold() {
        wallet.hold("r1", Money.ofDollars("0.08"));

        assertThrows(IllegalStateException.class,
                () -> wallet.settle("r2", Money.ofDollars("0.08"), "image-best", "alpha"));
        assertThrows(IllegalArgumentException.class,
                () -> wallet.settle("r1", Money.ofDollars("0.16"), "image-best", "alpha"));

        assertEquals(Money.ofDollars("5.00"), wallet.balance());
        assertEquals(Money.ofDollars("0.08"), wallet.held());
    }

    /**
     * The ledger keeps entries only, never a balance.
     * A wallet that is created later on the same ledger works out the same balance from the entries, and starts with nothing on hold.
     */
    @Test
    public void testBalanceIsRebuiltFromTheLedger() {
        charge("r1", "0.08");
        wallet.hold("r2", Money.ofDollars("1.00"));

        Wallet restarted = new Accounts(ledger, clock::get).walletOf(USER);

        assertEquals(Money.ofDollars("4.92"), restarted.balance());
        assertEquals(Money.ZERO, restarted.held());
    }

    /**
     * Spending within a period counts the charges of that period only: not the top-up, not the money on hold, and not a charge that is older than the period.
     */
    @Test
    public void testSpentWithinCountsOnlyTheChargesOfThePeriod() {
        charge("r1", "0.08");
        clock.addAndGet(Duration.ofHours(2).toMillis());
        charge("r2", "0.04");
        wallet.hold("r3", Money.ofDollars("1.00"));

        assertEquals(Money.ofDollars("0.04"), wallet.spentWithin(Duration.ofHours(1)));
        assertEquals(Money.ofDollars("0.12"), wallet.spentWithin(Duration.ofHours(2)));

        clock.addAndGet(1);
        assertEquals(Money.ofDollars("0.04"), wallet.spentWithin(Duration.ofHours(2)));
    }

    /**
     * Amounts that make no sense are rejected, and so is a second hold for the same request.
     */
    @Test
    public void testRejectsInvalidCalls() {
        assertThrows(IllegalArgumentException.class, () -> wallet.topUp(Money.ZERO));
        assertThrows(IllegalArgumentException.class, () -> wallet.hold("r1", new Money(-1)));

        wallet.hold("r1", Money.ofDollars("1.00"));
        assertThrows(IllegalStateException.class,
                () -> wallet.hold("r1", Money.ofDollars("1.00")));
        assertThrows(IllegalArgumentException.class,
                () -> wallet.settle("r1", new Money(-1), "image-best", "alpha"));
    }

    /**
     * A wallet with five dollars on a ledger that the test can break.
     *
     * @param breakable the ledger to put the wallet on
     * @return the wallet
     */
    private Wallet walletOn(BreakableLedger breakable) {
        Wallet onBreakable = new Accounts(breakable, clock::get).walletOf(USER);
        onBreakable.topUp(Money.ofDollars("5.00"));
        return onBreakable;
    }

    /**
     * A top-up that the ledger cannot keep does not happen: the balance stays what it was.
     */
    @Test
    public void testATopUpTheLedgerCannotKeepDoesNotHappen() {
        BreakableLedger breakable = new BreakableLedger();
        Wallet onBreakable = walletOn(breakable);
        breakable.breakDown();

        assertThrows(IllegalStateException.class,
                () -> onBreakable.topUp(Money.ofDollars("2.00")));

        assertEquals(Money.ofDollars("5.00"), onBreakable.balance());
        assertEquals(1, onBreakable.entries().size());
    }

    /**
     * A charge that the ledger cannot keep is not taken, and its hold ends, so the money is
     * free again. A wallet built again from the same ledger shows the same balance: the wallet
     * never says something the ledger does not.
     */
    @Test
    public void testAChargeTheLedgerCannotKeepIsNotTaken() {
        BreakableLedger breakable = new BreakableLedger();
        Wallet onBreakable = walletOn(breakable);
        onBreakable.hold("r1", Money.ofDollars("0.08"));
        breakable.breakDown();

        assertThrows(IllegalStateException.class,
                () -> onBreakable.settle("r1", Money.ofDollars("0.08"), "image-best", "alpha"));

        assertEquals(Money.ofDollars("5.00"), onBreakable.balance());
        assertEquals(Money.ofDollars("5.00"), onBreakable.available());
        Wallet rebuilt = new Accounts(breakable, clock::get).walletOf(USER);
        assertEquals(onBreakable.balance(), rebuilt.balance());
    }

}