/**
 * File Name: TestProviderRegistry.java
 * Description: Unit tests of ProviderRegistry: finding a provider and its circuit breaker.
 */

package modelrouter.provider;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests of the registry: every provider is found by its id and has a breaker of its own.
 */
public class TestProviderRegistry {

    private AtomicLong clock;
    private SimulatedProvider alpha;
    private SimulatedProvider beta;
    private ProviderRegistry registry;

    /**
     * Before every test: a registry with two providers, alpha and beta, and a clock the test can move.
     */
    @Before
    public void setUp() {
        clock = new AtomicLong(1_000_000L);
        alpha = new SimulatedProvider("alpha");
        beta = new SimulatedProvider("beta");
        registry = new ProviderRegistry(clock::get);
        registry.register(alpha);
        registry.register(beta);
    }

    /**
     * A registered provider is found by its id.
     * Asking for an id nobody registered gives an empty answer, not an error.
     */
    @Test
    public void testFindsAProviderByItsId() {
        assertSame(alpha, registry.providerOf("alpha").orElseThrow());
        assertSame(beta, registry.providerOf("beta").orElseThrow());
        assertTrue(registry.providerOf("gamma").isEmpty());
    }

    /**
     * Product rule 10, with the numbers the registry gives every breaker: three failures in a row block a provider for thirty seconds.
     * The breaker of another provider is not touched.
     */
    @Test
    public void testEveryProviderHasABreakerOfItsOwn() {
        registry.breakerOf("alpha").recordFailure();
        registry.breakerOf("alpha").recordFailure();
        assertTrue(registry.breakerOf("alpha").allowRequest());

        registry.breakerOf("alpha").recordFailure();
        assertFalse(registry.breakerOf("alpha").allowRequest());
        assertTrue(registry.breakerOf("beta").allowRequest());

        clock.addAndGet(29_999);
        assertFalse(registry.breakerOf("alpha").allowRequest());
        clock.addAndGet(1);
        assertTrue(registry.breakerOf("alpha").allowRequest());
    }

    /**
     * Values that make no sense are rejected, and so is a second provider with an id that is already taken.
     */
    @Test
    public void testRejectsInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> new ProviderRegistry(null));
        assertThrows(IllegalArgumentException.class, () -> registry.register(null));
        assertThrows(IllegalArgumentException.class,
                () -> registry.register(new SimulatedProvider("alpha")));
        assertThrows(IllegalArgumentException.class, () -> registry.breakerOf("gamma"));
    }

}
