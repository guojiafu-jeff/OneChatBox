/**
 * File Name: InMemoryLedger.java
 * Description: A ledger that keeps its entries in memory.
 */

package modelrouter.wallet;

import java.util.ArrayList;
import java.util.List;

/**
 * A ledger that keeps its entries in a list in memory.
 * They are gone when the program stops.
 * Repository pattern: this is one concrete implementation of the Repository.
 */
public final class InMemoryLedger implements Ledger {

    private final List<LedgerEntry> entries = new ArrayList<>();

    /**
     * Keep one more entry, after all the earlier ones.
     *
     * @param entry the entry to keep
     */
    @Override
    public synchronized void save(LedgerEntry entry) {
        entries.add(entry);
    }

    /**
     * Find every entry of one user.
     *
     * @param userId the user to look for
     * @return a copy of the user's entries, oldest first; the copy cannot be modified
     */
    @Override
    public synchronized List<LedgerEntry> entriesOf(String userId) {
        List<LedgerEntry> result = new ArrayList<>();
        for (LedgerEntry entry : entries)  {
            if (entry.userId().equals(userId)) {
                result.add(entry);
            }
        }
        return List.copyOf(result);
    }

}













