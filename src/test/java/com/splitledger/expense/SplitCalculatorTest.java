package com.splitledger.expense;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SplitCalculatorTest {

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }

    private static BigDecimal sum(List<BigDecimal> values) {
        return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void equalSplitOf100Into3GivesTheLeftoverCentToTheFirstParticipant() {
        List<BigDecimal> shares = SplitCalculator.equal(money("100.00"), 3);

        assertThat(shares).containsExactly(money("33.34"), money("33.33"), money("33.33"));
        assertThat(sum(shares)).isEqualByComparingTo("100.00");
    }

    @Test
    void equalSplitHandsOutSeveralLeftoverCentsOneEachInOrder() {
        // 0.05 / 3 = 0.01 each, 0.02 left over -> first two get an extra cent.
        assertThat(SplitCalculator.equal(money("0.05"), 3))
                .containsExactly(money("0.02"), money("0.02"), money("0.01"));
    }

    @Test
    void equalSplitWithoutRemainderIsEven() {
        assertThat(SplitCalculator.equal(money("10.00"), 4))
                .containsExactly(money("2.50"), money("2.50"), money("2.50"), money("2.50"));
    }

    @Test
    void equalSplitOfOneCentAmongThree() {
        assertThat(SplitCalculator.equal(money("0.01"), 3))
                .containsExactly(money("0.01"), money("0.00"), money("0.00"));
    }

    @ParameterizedTest
    @CsvSource({"100.00,3", "0.01,7", "999999.99,13", "10,6", "1234.57,9", "50.5,11"})
    void equalSplitAlwaysSumsExactlyToTotalAndSharesDifferByAtMostOneCent(String total, int n) {
        List<BigDecimal> shares = SplitCalculator.equal(money(total), n);

        assertThat(shares).hasSize(n).allSatisfy(s -> assertThat(s.scale()).isEqualTo(2));
        assertThat(sum(shares)).isEqualByComparingTo(total);
        BigDecimal max = shares.stream().max(BigDecimal::compareTo).orElseThrow();
        BigDecimal min = shares.stream().min(BigDecimal::compareTo).orElseThrow();
        assertThat(max.subtract(min)).isLessThanOrEqualTo(money("0.01"));
    }

    @Test
    void equalSplitRejectsMoreThanTwoDecimals() {
        assertThatThrownBy(() -> SplitCalculator.equal(money("10.005"), 2))
                .isInstanceOf(InvalidExpenseException.class)
                .extracting(e -> ((InvalidExpenseException) e).getDetail())
                .asString().contains("at most 2 decimal places");
    }

    @Test
    void exactSplitMatchingTotalIsAcceptedAndNormalised() {
        assertThat(SplitCalculator.exact(money("100"), List.of(money("60"), money("40.0"))))
                .containsExactly(money("60.00"), money("40.00"));
    }

    @Test
    void exactSplitThatDoesNotAddUpIsRejected() {
        assertThatThrownBy(() -> SplitCalculator.exact(money("100.00"), List.of(money("60.00"), money("39.99"))))
                .isInstanceOf(InvalidExpenseException.class)
                .extracting(e -> ((InvalidExpenseException) e).getDetail())
                .isEqualTo("Split amounts add up to 99.99 but totalAmount is 100.00.");
    }

    @Test
    void exactSplitWithNegativeAmountIsRejected() {
        assertThatThrownBy(() -> SplitCalculator.exact(money("10.00"), List.of(money("15.00"), money("-5.00"))))
                .isInstanceOf(InvalidExpenseException.class)
                .extracting(e -> ((InvalidExpenseException) e).getDetail())
                .isEqualTo("Split amounts must not be negative.");
    }

    @Test
    void exactSplitAllowsZeroShares() {
        assertThat(SplitCalculator.exact(money("10.00"), List.of(money("10.00"), money("0"))))
                .containsExactly(money("10.00"), money("0.00"));
    }

    @Test
    void exactSplitNeedsAtLeastOneShare() {
        assertThatThrownBy(() -> SplitCalculator.exact(money("10.00"), List.of()))
                .isInstanceOf(InvalidExpenseException.class);
    }
}
