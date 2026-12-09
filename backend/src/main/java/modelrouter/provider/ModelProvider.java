/**
 * File Name: ModelProvider.java
 * Description: The one interface the application knows about a company that runs models.
 */

package modelrouter.provider;

import modelrouter.core.GenerationListener;
import modelrouter.core.GenerationRequest;

/**
 * A company that can run models for us.
 * This interface is all the rest of the application knows about a provider.
 * Every company gets one class that implements it.
 * Adding a provider means writing one such class and registering it; the code that calls providers does not change.
 */
public interface ModelProvider {

    /**
     * Give the name of this provider, as it is written in the offers of the catalog.
     *
     * @return the provider id
     */
    String id();

    /**
     * Run one request and wait until it is finished.
     * While the call is running, text and progress messages go to the listener.
     *
     * @param upstreamModel the name this provider uses for the model
     * @param request what the user asked for
     * @param listener receives text as soon as it exists, and the progress of a long job
     * @return the output and what was used to produce it
     * @throws ProviderException if the provider could not produce a result
     */
    ProviderResult generate(String upstreamModel, GenerationRequest request, GenerationListener listener) throws ProviderException;

}













