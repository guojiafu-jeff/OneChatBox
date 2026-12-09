/**
 * File Name: Money.java
 * Description: An exact amount of money, counted in millionths of a US dollar.
 */

package modelrouter.core;

import java.math.BigDecimal;

/**
 * An amount of money, stored as a whole number of millionths of a US dollar.
 * Whole numbers make every sum exact, which a double cannot promise, and a millionth of a dollar is small enough to express the price of a single token.
 * Immutable: every operation returns a new object.
 *
 * @param micros the amount in millionths of a dollar; 1,000,000 is one dollar
 */
public record Money(long micros) {

    /** No money at all. */
    public static final Money ZERO = new Money(0);

    /**
     * Create an amount from a number of dollars written as text.
     * Text is used instead of a double so that "0.10" means exactly ten cents.
     *
     * @param dollars the amount in dollars, for example "1.20" or "0.00003"
     * @return the amount
     * @throws NumberFormatException if the text is not a number
     * @throws ArithmeticException if the amount has more than six decimal places
     */
    public static Money ofDollars(String dollars) {
        return new Money(new BigDecimal(dollars).movePointRight(6).longValueExact());
    }

    /**
     * Add another amount to this one.
     *
     * @param other the amount to add
     * @return the sum, as a new object
     */
    public Money plus(Money other) {
        return new Money(Math.addExact(micros, other.micros));
    }

    /**
     * Subtract another amount from this one.
     *
     * @param other the amount to take away
     * @return the difference, as a new object
     */
    public Money minus(Money other) {
        return new Money(Math.subtractExact(micros, other.micros));
    }

    /**
     * Multiply this amount by a whole number, for example a unit price by a quantity.
     *
     * @param quantity how many times to count this amount
     * @return the product, as a new object
     */
    public Money times(long quantity) {
        return new Money(Math.multiplyExact(micros, quantity));
    }

    /**
     * Compare this amount with another one.
     *
     * @param other the amount to compare with
     * @return true if this amount is strictly larger than the other
     */
    public boolean isMoreThan(Money other) {
        return micros > other.micros;
    }

    /**
     * Show the amount in dollars with at least two decimal places and no unneeded zeros, for example "$1.20" or "$0.000123".
     *
     * @return the amount as text
     */
    @Override
    public String toString() {
        BigDecimal dollars = BigDecimal.valueOf(micros, 6).stripTrailingZeros();
        if (dollars.scale() < 2) {
            dollars = dollars.setScale(2);
        }
        return "$" + dollars.toPlainString();
    }

}


























