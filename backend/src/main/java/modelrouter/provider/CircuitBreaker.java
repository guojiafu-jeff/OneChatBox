/**
 * File Name: CircuitBreaker.java
 * Description: Remembers the recent failures of one provider and says when to stop calling it.
 */

package modelrouter.provider;

import java.time.Duration;
import java.util.function.LongSupplier;

/**
 * Circuit Breaker pattern: this class is the breaker. Every provider has one.
 * The code that calls a provider asks allowRequest() before the call, and reports the outcome with recordSuccess() or recordFailure() after it.
 * How the state changes is decided in this class and nowhere else.
 */
public final class CircuitBreaker {

    /**
     * The three states of a breaker.
     */
    public enum State {
        /** Normal: calls go through. */
        CLOSED,

        /** Too many failures in a row: calls are blocked until the cooldown is over. */
        OPEN,

        /** The cooldown is over: a trial call goes through and decides what happens next. */
        HALF_OPEN
    }

    private final int failureThreshold;
    private final long cooldownMillis;
    private final LongSupplier clock;
    private State state = State.CLOSED;
    private int consecutiveFailures;
    private long openedAt;

    /**
     * Create a breaker in the closed state.
     *
     * @param failureThreshold how many failures in a row open the breaker
     * @param cooldown how long an open breaker blocks calls
     * @param clock tells the current time in milliseconds
     * @throws IllegalArgumentException if a value is missing, the threshold is below one, or
     *     the cooldown is not longer than zero
     */
    public CircuitBreaker(int failureThreshold, Duration cooldown, LongSupplier clock) {
        if (cooldown == null || clock == null) {
            throw new IllegalArgumentException("a cooldown and a clock are required");
        }
        if (failureThreshold < 1 || cooldown.isZero() || cooldown.isNegative()) {
            throw new IllegalArgumentException("the threshold must be at least one and the cooldown longer than zero");
        }
        this.failureThreshold = failureThreshold;
        this.cooldownMillis = cooldown.toMillis();
        this.clock = clock;
    }

    /**
     * Ask whether the provider may be called now.
     * An open breaker whose cooldown is over becomes half open and lets a trial call through.
     *
     * @return false while the breaker is open, true otherwise
     */
    public synchronized boolean allowRequest() {
        if (state == State.OPEN && clock.getAsLong() - openedAt >= cooldownMillis) {
            state = State.HALF_OPEN;
        }
        return state != State.OPEN;
    }

    /**
     * Report that a call succeeded. The breaker closes and forgets the earlier failures.
     */
    public synchronized void recordSuccess() {
        state = State.CLOSED;
        consecutiveFailures = 0;
    }

    /**
     * Report that a call failed.
     * The breaker opens when the trial call fails, or when the failures in a row reach the threshold. The cooldown starts at this moment.
     */
    public synchronized void recordFailure() {
        consecutiveFailures++;
        if (state == State.HALF_OPEN || consecutiveFailures >= failureThreshold) {
            state = State.OPEN;
            openedAt = clock.getAsLong();
        }
    }

    /**
     * Give the current state.
     *
     * @return the state the breaker was left in by the last call of the three methods above
     */
    public synchronized State state() {
        return state;
    }

}












