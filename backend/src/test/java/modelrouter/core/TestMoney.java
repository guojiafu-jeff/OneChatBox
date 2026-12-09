/**
 * File Name: TestMoney.java
 * Description: Unit tests of Money: exact arithmetic, comparison and how an amount is printed.
 */

package modelrouter.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Tests of the Money value type.
 */
public class TestMoney {

    /**
     * Ten cents plus twenty cents is exactly thirty cents.
     * With the type double, 0.1 + 0.2 is 0.30000000000000004.
     */
    @Test
    public void testAdditionIsExact() {
        Money sum = Money.ofDollars("0.10").plus(Money.ofDollars("0.20"));

        assertEquals(Money.ofDollars("0.30"), sum);
        assertEquals(300_000L, sum.micros());
    }

    /**
     * A unit price times a quantity: 500 tokens at $0.000003 each cost $0.0015.
     */
    @Test
    public void testTimesMultipliesAUnitPrice() {
        Money pricePerToken = Money.ofDollars("0.000003");

        assertEquals(Money.ofDollars("0.0015"), pricePerToken.times(500));
    }

    /**
     * minus() gives the difference, and isMoreThan() is strict: an amount is not more than itself.
     */
    @Test
    public void testMinusAndIsMoreThan() {
        Money ten = Money.ofDollars("10");
        Money four = Money.ofDollars("4");

        assertEquals(Money.ofDollars("6"), ten.minus(four));
        assertTrue(ten.isMoreThan(four));
        assertFalse(four.isMoreThan(ten));
        assertFalse(ten.isMoreThan(ten));
    }

    /**
     * An amount is printed with at least two decimal places and without unneeded zeros.
     */
    @Test
    public void testPrintsAsDollars() {
        assertEquals("$1.20", Money.ofDollars("1.2").toString());
        assertEquals("$0.000315", Money.ofDollars("0.000315").toString());
        assertEquals("$10.00", Money.ofDollars("10").toString());
        assertEquals("$0.00", Money.ZERO.toString());
    }

    /**
     * A millionth of a dollar is the smallest amount. Anything finer is refused, not rounded.
     */
    @Test
    public void testRejectsMoreThanSixDecimalPlaces() {
        assertThrows(ArithmeticException.class, () -> Money.ofDollars("0.0000001"));
    }

}
