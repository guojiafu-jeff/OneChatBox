/**
 * File Name: Ledger.java
 * Description: Where ledger entries are kept. The code that uses it does not know how.
 */

package modelrouter.wallet;

import java.util.List;

/**
 * The place where ledger entries are kept.
 * Repository pattern: this interface is the Repository.
 * To the code that uses it, it looks like a collection of entries, whether they live in memory, in a file or in a database is hidden behind it.
 */
public interface Ledger {

    /**
     * Keep one more entry. An entry is never changed or removed afterwards.
     *
     * @param entry the entry to keep
     */
    void save(LedgerEntry entry);

    /**
     * Find every entry of one user.
     *
     * @param userId the user to look for
     * @return the user's entries, oldest first
     */
    List<LedgerEntry> entriesOf(String userId);

}
