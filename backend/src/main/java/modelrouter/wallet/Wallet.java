/**
 * File Name: Wallet.java
 * Description: One user's money: the balance, the amounts on hold and the user's ledger entries.
 */

package modelrouter.wallet;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import modelrouter.core.Money;

/**
 * One user's money.
 * A request is paid for in two steps:
 * 1. Before a provider is called, the most the request can cost is put on hold: it stays in the balance but can no longer be spent.
 * 2. When the request has ended, the hold ends too: either the real cost is charged (settle) or nothing is (release).
 *
 * Repository pattern: the wallet is the code that uses the Repository.
 * It knows the {@link Ledger} interface and nothing about how the entries are stored.
 *
 * Every method that reads or changes the money is synchronized, so that checking what is available and holding it is a single step that two requests cannot do at the same time.
 */
public final class Wallet {

    private final String userId;
    private final Ledger ledger;
    private final LongSupplier clock;

    // The amount on hold for each running request, by request id. A hold is not money that moved, so it is kept here and never written to the ledger.
    private final Map<String, Money> holds = new HashMap<>();
    private Money balance = Money.ZERO;

    /**
     * Create the wallet of one user.
     * The ledger keeps entries, never a balance.
     * The balance field is worked out here once from the user's entries, then kept up to date in memory.
     * This constructor is not public, because {@link Accounts} creates the wallets and keeps exactly one for each user.
     *
     * @param userId the user the wallet belongs to
     * @param ledger where the entries are kept
     * @param clock gives the current time in milliseconds
     */
    Wallet(String userId, Ledger ledger, LongSupplier clock) {
        this.userId = userId;
        this.ledger = ledger;
        this.clock = clock;
        for (LedgerEntry entry : ledger.entriesOf(userId)) {
            if (entry.type() == LedgerEntry.Type.TOP_UP) {
                balance = balance.plus(entry.amount());
            } else {
                balance = balance.minus(entry.amount());
            }
        }
    }

    /**
     * Add money to the wallet and write a top-up entry to the ledger.
     * The entry is saved first, if the ledger cannot keep it, the balance does not change.
     *
     * @param amount how much to add
     * @throws IllegalArgumentException if the amount is not more than zero
     */
    public synchronized void topUp(Money amount) {
        if (!amount.isMoreThan(Money.ZERO)) {
            throw new IllegalArgumentException("a top-up must be more than zero");
        }
        ledger.save(new LedgerEntry(clock.getAsLong(), userId, LedgerEntry.Type.TOP_UP, amount, null, null, null));
        balance = balance.plus(amount);
    }

    /**
     * Put money on hold for a request. If the wallet cannot cover it, nothing changes.
     *
     * @param requestId the request the money is held for
     * @amount the most the request can cost
     * @return if the money is now on hold, false if not enough money is available
     * @throws IllegalArgumentException if the amount is negative
     * @throws IllegalStateException if the request already has money on hold
     */
    public synchronized boolean hold(String requestId, Money amount) {
        if (Money.ZERO.isMoreThan(amount)) {
            throw new IllegalArgumentException("a hold cannot be negative");
        }
        if (holds.containsKey(requestId)) {
            throw new IllegalStateException("the request already has a hold: " + requestId);
        }
        if (amount.isMoreThan(available())) {
            return false;
        }
        holds.put(requestId, amount);
        return true;
    }

    /**
     * End the hold of a request and charge what the request really cost. The charge is written to the ledger.
     * The hold ends first, and the entry is saved before the balance changes.
     * If the ledger cannot keep the entry, nothing is charged and the money is free again.
     *
     * @param requestId the request that has completed
     * @param actualCost the real cost of the request
     * @param modelId the model the request used
     * @param providerId the provider that served the request
     * @throws IllegalStateException if the request has no money on hold
     * @throws IllegalArgumentException if the cost is negative or more than the amount on hold
     */
    public synchronized void settle(String requestId, Money actualCost, String modelId, String providerId) {
        Money onHold = holds.get(requestId);
        if (onHold == null) {
            throw new IllegalStateException("the request has no hold: " + requestId);
        }
        if (Money.ZERO.isMoreThan(actualCost) || actualCost.isMoreThan(onHold)) {
            throw new IllegalArgumentException("the cost must be between zero and the hold");
        }
        holds.remove(requestId);
        ledger.save(new LedgerEntry(clock.getAsLong(), userId, LedgerEntry.Type.CHARGE, actualCost, requestId, modelId, providerId));
        balance = balance.minus(actualCost);
    }

    /**
     * End the hold of a request without charging anything.
     * A request that has no hold is left alone, so calling this twice does not harm.
     *
     * @param requestId the request that did not complete
     */
    public synchronized void release(String requestId) {
        holds.remove(requestId);
    }

    /**
     * Get the balance: all the money in the wallet, including the amounts on hold.
     *
     * @return the balance
     */
    public synchronized Money balance() {
        return balance;
    }

    /**
     * Get the total of the amounts on hold for the requests that are running now.
     *
     * @return the money on hold
     */
    public synchronized Money held() {
        Money total = Money.ZERO;
        for (Money amount : holds.values()) {
            total = total.plus(amount);
        }
        return total;
    }

    /**
     * Get the money a new request can still use: the balance minus the money on hold.
     *
     * @return the money that is available
     */
    public synchronized Money available() {
        return balance.minus(held());
    }

    /**
     * Add up the charges of the most recent period.
     * A charge made exactly one window ago still counts.
     * Top-ups and money on hold are not charges and are not counted.
     *
     * @param window how far back to look from now, for example 24 hours
     * @return the total charged within the window
     */
    public synchronized Money spentWithin(Duration window) {
        long windowStart = clock.getAsLong() - window.toMillis();
        Money total = Money.ZERO;
        for (LedgerEntry entry : ledger.entriesOf(userId)) {
            if (entry.type() == LedgerEntry.Type.CHARGE && entry.timeMillis() >= windowStart) {
                total = total.plus(entry.amount());
            }
        }
        return total;
    }

    /**
     * List this user's ledger entries: every top-up and every charge.
     *
     * @return the entries, oldest first
     */
    public List<LedgerEntry> entries() {
        return ledger.entriesOf(userId);
    }

}




















