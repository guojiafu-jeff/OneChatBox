/**
 * File Name: LedgerEntry.java
 * Description: One line of the ledger: money one user added, or money one request cost.
 */

package modelrouter.wallet;

import modelrouter.core.Money;

/**
 * One line of the ledger. Entries are only ever added, never changed or removed.
 * A top-up has no request behind it, so its last three fields are null.
 *
 * @param timeMillis when the money moved, in milliseconds
 * @param userId whose money it is
 * @param type whether the money came in or went out
 * @param amount how much money moved; never negative
 * @param requestId the request that was charged; null for a top-up
 * @param modelId the model the request used; null for a top-up
 * @param providerId the provider that served the request; null for a top-up
 */
public record LedgerEntry(long timeMillis, String userId, Type type, Money amount, String requestId, String modelId, String providerId) {

    /** The two kinds of entry. */
    public enum Type {
        /** Money the user added to the wallet. */
        TOP_UP,

        /** Money taken from the wallet for a completed request. */
        CHARGE,
    }

}











