/**
 * File Name: BreakableLedger.java
 * Description: A ledger for tests that can be made to fail on purpose.
 */

package modelrouter.wallet;

import java.util.List;

/**
 * A ledger in memory that a test can break.
 * After breakDown() every save fails, the way a database fails when the disk is full or the
 * file cannot be written. Reading keeps working, so the test can look at what was kept before.
 */
public final class BreakableLedger implements Ledger {

    private final Ledger inner = new InMemoryLedger();
    private boolean broken;

    /**
     * From now on, refuse every new entry.
     */
    public synchronized void breakDown() {
        broken = true;
    }

    /**
     * Keep one more entry, unless the ledger was broken.
     *
     * @param entry the entry to keep
     * @throws IllegalStateException if the ledger was broken
     */
    @Override
    public synchronized void save(LedgerEntry entry) {
        if (broken) {
            throw new IllegalStateException("The ledger cannot be written");
        }
        inner.save(entry);
    }

    /**
     * Find every entry of one user.
     *
     * @param userId the user to look for
     * @return the user's entries, oldest first
     */
    @Override
    public synchronized List<LedgerEntry> entriesOf(String userId) {
        return inner.entriesOf(userId);
    }

}

