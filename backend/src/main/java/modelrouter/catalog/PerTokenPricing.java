/**
 * File Name: PerTokenPricing.java
 * Description: The pricing rule of text models: one price per token read, one per token written.
 */

package modelrouter.catalog;

import modelrouter.core.GenerationRequest;
import modelrouter.core.Money;
import modelrouter.core.Usage;

/**
 * Strategy pattern: a ConcreteStrategy.
 * A text model is billed by the token, with one price for the tokens it reads and another for the tokens it writes.
 * Both prices are given per million tokens.
 * How many tokens a request will use is not known before the call, so the estimate is an upper bond.
 * The real cost is worked out afterwards from the usage the provider reports.
 *
 * @param inputPerMillion the price of one million tokens read by the model
 * @param outputPerMillion the price of one million tokens written by the model
 */
public record PerTokenPricing(Money inputPerMillion, Money outputPerMillion) implements PricingRule {

    // On purpose too high
    private static final long TOKENS_PER_CHAR_UPPER_BOUND = 2;
    private static final long ONE_MILLION = 1_000_000L;

    /**
     * Price a request as if it used as many tokens as it possibly can (2 tokens for every character that is sent, and an answer as long as the request allows).
     *
     * @param request the request to price
     * @return the upper bound of the cost
     */
    @Override
    public Money estimate(GenerationRequest request) {
        long inputTokens = request.inputChars() * TOKENS_PER_CHAR_UPPER_BOUND;
        return cost(inputTokens, request.maxOutputTokens());
    }

    /**
     * Price the tokens that were really used.
     *
     * @param usage what the provider reports it used
     * @return the cost if the tokens read plus the cost of the tokens written
     */
    @Override
    public Money actual(Usage usage) {
        return cost(usage.inputTokens(), usage.outputTokens());
    }

    /**
     * Price a number of tokens.
     * A fraction of a millionth of a dollar is rounded up.
     *
     * @param inputTokens tokens read by the model
     * @param outputTokens tokens written by the model
     * @return the cost of these tokens
     */
    private Money cost(long inputTokens, long outputTokens) {
        // The prices are per million tokens, so this sum is a million times the real cost.
        Money millionTimesCost = inputPerMillion.times(inputTokens).plus(outputPerMillion.times(outputTokens));

        return new Money(Math.ceilDiv(millionTimesCost.micros(), ONE_MILLION));
    }

}














