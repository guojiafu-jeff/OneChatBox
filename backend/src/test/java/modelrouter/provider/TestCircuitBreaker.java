/**
 * File Name: TestCircuitBreaker.java
 * Description: Unit tests of CircuitBreaker: the three states and what moves it between them.
 */

package modelrouter.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests of the circuit breaker (Circuit Breaker pattern), with a clock the test can move.
 */
public class TestCircuitBreaker {

    private static final Duration COOLDOWN = Duration.ofSeconds(30);

    private AtomicLong clock;
    private CircuitBreaker breaker;

    /**
     * Before every test: a breaker that opens after three failures in a row and stays open for thirty seconds.
     * These are the numbers of product rule 10.
     */
    @Before
    public void setUp() {
        clock = new AtomicLong(1_000_000L);
        breaker = new CircuitBreaker(3, COOLDOWN, clock::get);
    }

    /**
     * Report several failures, one after another.
     *
     * @param times how many failures to report
     */
    private void fail(int times) {
        for (int i = 0; i < times; i++) {
            breaker.recordFailure();
        }
    }

    /**
     * A new breaker is closed, and two failures in a row are not enough to open it.
     */
    @Test
    public void testStaysClosedBelowTheThreshold() {
        assertEquals(CircuitBreaker.State.CLOSED, breaker.state());

        fail(2);

        assertEquals(CircuitBreaker.State.CLOSED, breaker.state());
        assertTrue(breaker.allowRequest());
    }

    /**
     * Product rule 10: the third failure in a row opens the breaker, and an open breaker blocks calls.
     */
    @Test
    public void testOpensAfterThreeFailuresInARow() {
        fail(3);

        assertEquals(CircuitBreaker.State.OPEN, breaker.state());
        assertFalse(breaker.allowRequest());
    }

    /**
     * Only failures in a row count: a success in between starts the count again.
     */
    @Test
    public void testSuccessStartsTheCountAgain() {
        fail(2);
        breaker.recordSuccess();
        fail(2);

        assertEquals(CircuitBreaker.State.CLOSED, breaker.state());
    }

    /**
     * An open breaker blocks calls until the cooldown is over. Then it becomes half open and lets a trial call through.
     */
    @Test
    public void testBecomesHalfOpenWhenTheCooldownIsOver() {
        fail(3);

        clock.addAndGet(COOLDOWN.toMillis() - 1);
        assertFalse(breaker.allowRequest());
        assertEquals(CircuitBreaker.State.OPEN, breaker.state());

        clock.addAndGet(1);
        assertTrue(breaker.allowRequest());
        assertEquals(CircuitBreaker.State.HALF_OPEN, breaker.state());
    }

    /**
     * When the trial call succeeds, the breaker closes and the count starts from zero.
     */
    @Test
    public void testClosesWhenTheTrialCallSucceeds() {
        fail(3);
        clock.addAndGet(COOLDOWN.toMillis());
        assertTrue(breaker.allowRequest());

        breaker.recordSuccess();

        assertEquals(CircuitBreaker.State.CLOSED, breaker.state());
        fail(2);
        assertTrue(breaker.allowRequest());
    }

    /**
     * When the trial call fails, the breaker opens again at once, for a whole new cooldown.
     */
    @Test
    public void testOpensAgainWhenTheTrialCallFails() {
        fail(3);
        clock.addAndGet(COOLDOWN.toMillis());
        assertTrue(breaker.allowRequest());

        breaker.recordFailure();

        assertEquals(CircuitBreaker.State.OPEN, breaker.state());
        clock.addAndGet(COOLDOWN.toMillis() - 1);
        assertFalse(breaker.allowRequest());
        clock.addAndGet(1);
        assertTrue(breaker.allowRequest());
    }

    /**
     * Values that make no sense are rejected when a breaker is created.
     */
    @Test
    public void testRejectsInvalidValues() {
        assertThrows(IllegalArgumentException.class,
                () -> new CircuitBreaker(0, COOLDOWN, clock::get));
        assertThrows(IllegalArgumentException.class,
                () -> new CircuitBreaker(3, Duration.ZERO, clock::get));
        assertThrows(IllegalArgumentException.class,
                () -> new CircuitBreaker(3, null, clock::get));
        assertThrows(IllegalArgumentException.class,
                () -> new CircuitBreaker(3, COOLDOWN, null));
    }

}
