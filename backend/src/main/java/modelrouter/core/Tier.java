/**
 * File Name: Tier.java
 * Description: The three price levels a user chooses from instead of choosing a model.
 */

package modelrouter.core;

/**
 * The price level a user picks instead of a model name.
 * A tier is the user's answer to "how much is this task worth to me".
 * The application then uses the best model it has within that price level.
 * Which model belongs to which tier is data in the model catalog, not code.
 */
public enum Tier {
    /** Good enough for everyday tasks, at the lowest price. */
    SAVER,

    /** Does most tasks well. Used when the user picks no tier. */
    BALANCED,

    /** The strongest model available, whatever it costs. */
    BEST,
}
