/**
 * File Name: TestRoutingHandler.java
 * Description: Unit tests of the chain itself: passing a request on, and stopping the chain.
 */

package modelrouter.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.List;
import modelrouter.core.GenerationRequest;
import modelrouter.core.GenerationResult;
import modelrouter.core.Modality;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests of RoutingHandler with small handlers that only write down that they were visited.
 */
public class TestRoutingHandler {

    private static final String USER = "jeff";

    private List<String> visited;
    private RoutingContext textContext;

    /**
     * Before every test: an empty list of visited handlers, and the context of a text request.
     */
    @Before
    public void setUp() {
        visited = new ArrayList<>();
        GenerationRequest request = GenerationRequest.builder(USER, Modality.TEXT, "hello").build();
        textContext = new RoutingContext(request, text -> { });
    }

    /**
     * Create a handler that writes down its name and passes the request on.
     *
     * @param name the name to write down
     * @return the handler
     */
    private RoutingHandler passing(String name) {
        return new RoutingHandler() {
            @Override
            public GenerationResult handle(RoutingContext context) {
                visited.add(name);
                return passOn(context);
            }
        };
    }

    /**
     * Create a handler that writes down its name and gives the result itself.
     *
     * @param name the name to write down
     * @return the handler
     */
    private RoutingHandler answering(String name) {
        return new RoutingHandler() {
            @Override
            public GenerationResult handle(RoutingContext context) {
                visited.add(name);
                return GenerationResult.rejected(GenerationResult.Reason.NO_MODEL);
            }
        };
    }

    /**
     * The request visits the handlers in the order they were linked.
     * The chain stops at the handler that gives the result: the handler after it is never visited.
     */
    @Test
    public void testTheChainStopsAtTheHandlerThatGivesTheResult() {
        RoutingHandler first = passing("first");
        first.linkTo(passing("second")).linkTo(answering("third")).linkTo(passing("fourth"));

        GenerationResult result = first.handle(textContext);

        assertEquals(List.of("first", "second", "third"), visited);
        assertEquals(GenerationResult.Status.REJECTED, result.status());
    }

    /**
     * A chain in which every handler passes the request on has nobody who gives a result.
     * That is a mistake in how the chain was put together, so it is an error.
     */
    @Test
    public void testAChainWithoutAResultIsAnError() {
        RoutingHandler first = passing("first");
        first.linkTo(passing("second"));

        assertThrows(IllegalStateException.class, () -> first.handle(textContext));
        assertEquals(List.of("first", "second"), visited);
    }

    /**
     * Values that make no sense are rejected.
     */
    @Test
    public void testRejectsInvalidValues() {
        RoutingHandler handler = passing("first");
        assertThrows(IllegalArgumentException.class, () -> handler.linkTo(null));
        assertThrows(IllegalArgumentException.class,
                () -> new RoutingContext(null, text -> { }));
        assertThrows(IllegalArgumentException.class,
                () -> new RoutingContext(textContext.request(), null));
    }

}














