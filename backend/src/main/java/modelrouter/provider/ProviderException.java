/**
 * File Name: ProviderException.java
 * Description: The exception a provider throws when a call does not produce a result.
 */

package modelrouter.provider;

/**
 * A provider call that did not produce a result.
 * The exception says whether another provider might succeed with the same request.
 * The code that calls providers uses this to decide between trying the next provider and giving up.
 */
public final class ProviderException extends Exception {

    private final boolean retryable;

    /**
     * Create an exception.
     *
     * @param message what went wrong
     * @param retryable true when another provider may succeed (timeout, rate limit, outage); false when the request itself is the problem (the content was refused)
     */
    public ProviderException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    /**
     * Tell whether it makes sense to try another provider.
     *
     * @return true if another provider may succeed
     */
    public boolean isRetryable() {
        return retryable;
    }

}







