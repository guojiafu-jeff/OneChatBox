/**
 * File Name: TestPricingRule.java
 * Description: Unit tests of the three pricing rules: the estimate and the real cost of each.
 */

package modelrouter.catalog;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import modelrouter.core.GenerationRequest;
import modelrouter.core.Modality;
import modelrouter.core.Money;
import modelrouter.core.Usage;
import org.junit.Test;

/**
 * Tests of the pricing rules (Strategy pattern).
 */
public class TestPricingRule {

    private static final String USER = "jeff";

    /**
     * A text estimate is an upper bound: two tokens for every character sent, and the answer counted at its full limit.
     */
    @Test
    public void testTextEstimateIsAnUpperBound() {
        PricingRule rule = new PerTokenPricing(Money.ofDollars("3"), Money.ofDollars("15"));
        GenerationRequest request = GenerationRequest.builder(USER, Modality.TEXT, "hello world")
                .maxOutputTokens(1000)
                .build();

        // 11 characters count as 22 tokens: 22 x $3 + 1000 x $15, per million tokens.
        assertEquals(Money.ofDollars("0.015066"), rule.estimate(request));
    }

    /**
     * The real cost of a text request comes from the tokens the provider reports, and a fraction of a millionth of a dollar is rounded up.
     */
    @Test
    public void testTextCostUsesTheReportedTokensAndRoundsUp() {
        PricingRule rule = new PerTokenPricing(Money.ofDollars("3"), Money.ofDollars("15"));
        PricingRule cheap = new PerTokenPricing(Money.ofDollars("0.25"), Money.ofDollars("1.25"));

        // 1200 x $3 + 300 x $15, per million tokens.
        assertEquals(Money.ofDollars("0.0081"), rule.actual(Usage.ofTokens(1200, 300)));
        // 3 x $0.25 + 2 x $1.25, per million tokens, is 3.25 millionths of a dollar.
        assertEquals(new Money(4), cheap.actual(Usage.ofTokens(3, 2)));
    }

    /**
     * Pictures and seconds are chosen in the request, so the price of an image or a video is exact before the call: the estimate equals the real cost.
     */
    @Test
    public void testImageAndVideoPricesAreExactBeforeTheCall() {
        PricingRule perImage = new PerImagePricing(Money.ofDollars("0.08"));
        GenerationRequest image = GenerationRequest.builder(USER, Modality.IMAGE, "a red bicycle")
                .imageCount(3)
                .build();
        assertEquals(Money.ofDollars("0.24"), perImage.estimate(image));
        assertEquals(Money.ofDollars("0.24"), perImage.actual(Usage.ofImages(3)));

        PricingRule perSecond = new PerSecondPricing(Money.ofDollars("0.24"));
        GenerationRequest video = GenerationRequest.builder(USER, Modality.VIDEO, "a cat surfing")
                .durationSeconds(5)
                .build();
        assertEquals(Money.ofDollars("1.20"), perSecond.estimate(video));
        assertEquals(Money.ofDollars("1.20"), perSecond.actual(Usage.ofSeconds(5)));
    }

    /**
     * Strategy pattern: the caller holds a PricingRule and makes the same call whichever rule it is. Each rule reads its own part of the usage.
     */
    @Test
    public void testTheSameCallWorksForEveryRule() {
        List<PricingRule> rules = List.of(
                new PerTokenPricing(Money.ofDollars("3"), Money.ofDollars("15")),
                new PerImagePricing(Money.ofDollars("0.08")),
                new PerSecondPricing(Money.ofDollars("0.24")));
        Usage usage = new Usage(1_000_000L, 0L, 2, 5);

        List<Money> costs = new ArrayList<>();
        for (PricingRule rule : rules) {
            costs.add(rule.actual(usage));
        }

        assertEquals(
                List.of(Money.ofDollars("3"), Money.ofDollars("0.16"), Money.ofDollars("1.20")),
                costs);
    }

}
