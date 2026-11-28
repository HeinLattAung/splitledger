package com.splitledger.expense;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure money arithmetic for splitting an expense. All results have {@link #SCALE} decimal
 * places and always add up to exactly the total; nothing here ever uses floating point.
 */
public final class SplitCalculator {

    /** Decimal places for amounts (cents). */
    public static final int SCALE = 2;

    private static final BigDecimal ONE_UNIT = BigDecimal.ONE.movePointLeft(SCALE); // 0.01

    private SplitCalculator() {
    }

    /**
     * Splits {@code total} into {@code participants} shares that differ by at most one cent.
     *
     * <p>Every share starts as the total divided by N, rounded <em>down</em> to cents. The cents
     * that are left over (always fewer than N) are handed out one each, starting from index 0.
     * Callers decide who receives them by ordering participants (the service puts the payer first).
     * Example: 100.00 / 3 gives 33.33 each with 0.01 left, so the result is [33.34, 33.33, 33.33].
     */
    public static List<BigDecimal> equal(BigDecimal total, int participants) {
        BigDecimal amount = requireMoney(total, "totalAmount");
        if (amount.signum() <= 0) {
            throw new InvalidExpenseException("totalAmount must be greater than 0.");
        }
        if (participants < 1) {
            throw new InvalidExpenseException("An expense must be split between at least one member.");
        }

        BigDecimal count = BigDecimal.valueOf(participants);
        BigDecimal base = amount.divide(count, SCALE, RoundingMode.DOWN);
        // Leftover in whole cents; 0 <= leftoverCents < participants because base was rounded down.
        int leftoverCents = amount.subtract(base.multiply(count))
                .movePointRight(SCALE)
                .intValueExact();

        List<BigDecimal> shares = new ArrayList<>(participants);
        for (int i = 0; i < participants; i++) {
            shares.add(i < leftoverCents ? base.add(ONE_UNIT) : base);
        }
        return shares;
    }

    /**
     * Validates caller-supplied shares: each is non-negative with at most two decimals,
     * and together they equal {@code total} exactly. Returns them normalised to scale 2.
     */
    public static List<BigDecimal> exact(BigDecimal total, List<BigDecimal> shares) {
        BigDecimal amount = requireMoney(total, "totalAmount");
        if (amount.signum() <= 0) {
            throw new InvalidExpenseException("totalAmount must be greater than 0.");
        }
        if (shares == null || shares.isEmpty()) {
            throw new InvalidExpenseException("An EXACT split needs at least one split amount.");
        }

        List<BigDecimal> normalised = new ArrayList<>(shares.size());
        BigDecimal sum = BigDecimal.ZERO.setScale(SCALE);
        for (BigDecimal share : shares) {
            BigDecimal value = requireMoney(share, "split amount");
            if (value.signum() < 0) {
                throw new InvalidExpenseException("Split amounts must not be negative.");
            }
            normalised.add(value);
            sum = sum.add(value);
        }
        if (sum.compareTo(amount) != 0) {
            throw new InvalidExpenseException(
                    "Split amounts add up to " + sum.toPlainString()
                            + " but totalAmount is " + amount.toPlainString() + ".");
        }
        return normalised;
    }

    /** Rejects null and anything finer than a cent instead of silently rounding it away. */
    private static BigDecimal requireMoney(BigDecimal value, String name) {
        if (value == null) {
            throw new InvalidExpenseException(name + " is required.");
        }
        try {
            return value.setScale(SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new InvalidExpenseException(name + " must have at most " + SCALE + " decimal places.");
        }
    }
}
