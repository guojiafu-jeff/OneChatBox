/**
 * File Name: ProviderRegistry.java
 * Description: The providers that are switched on, each with a circuit breaker of its own.
 */

package modelrouter.provider;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * The providers the application may call, found by their id.
 * Registering a provider also creates the circuit breaker that watches it.
 */
public final class ProviderRegistry {

    private static final int FAILURE_THRESHOLD = 3;
    private static final Duration COOLDOWN = Duration.ofSeconds(30);

    private final LongSupplier clock;
    private final Map<String, ModelProvider> providers = new HashMap<>();
    private final Map<String, CircuitBreaker> breakers = new HashMap<>();

    /**
     * Create an empty registry.
     *
     * @param clock tells the current time in milliseconds; every breaker reads it
     * @throws IllegalArgumentException if the clock is missing
     */
    public ProviderRegistry(LongSupplier clock) {
        if (clock == null) {
            throw new IllegalArgumentException("clock is required");
        }
        this.clock = clock;
    }

    /**
     * Switch a provider on and give it a closed circuit breaker.
     *
     * @param provider the provider to add
     * @throws IllegalArgumentException if the provider is missing or its id is already taken
     */
    public synchronized void register(ModelProvider provider) {
        if (provider == null || providers.containsKey(provider.id())) {
            throw new IllegalArgumentException("the provider is missing or already registered");
        }
        providers.put(provider.id(), provider);
        breakers.put(provider.id(), new CircuitBreaker(FAILURE_THRESHOLD, COOLDOWN, clock));
    }

    /**
     * Find a provider by its id.
     *
     * @param providerId the id written in an offer of the catalog
     * @return the provider, or empty if no provider with this id is registered
     */
    public synchronized Optional<ModelProvider> providerOf(String providerId) {
        return Optional.ofNullable(providers.get(providerId));
    }

    /**
     * Find the circuit breaker of a provider.
     *
     * @param providerId the id of a registered provider
     * @return the breaker that watches this provider
     * @throws IllegalArgumentException if no provider with this id is registered
     */
    public synchronized CircuitBreaker breakerOf(String providerId) {
        CircuitBreaker breaker = breakers.get(providerId);
        if (breaker == null) {
            throw new IllegalArgumentException("no such provider: " + providerId);
        }
        return breaker;
    }

}
