package com.splitledger.balance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Test;

class DebtSimplifierTest {

    private static UUID user(int n) {
        return new UUID(0, n);
    }

    /** Builds balances for users 1..n from plain numbers, e.g. balances("-10", "0", "10"). */
    private static Map<UUID, BigDecimal> balances(String... amounts) {
        Map<UUID, BigDecimal> map = new LinkedHashMap<>();
        for (int i = 0; i < amounts.length; i++) {
            map.put(user(i + 1), new BigDecimal(amounts[i]));
        }
        return map;
    }

    /** Applies the transfers and checks that every balance ends at exactly zero. */
    private static void assertSettlesEveryone(Map<UUID, BigDecimal> balances, List<Transfer> transfers) {
        Map<UUID, BigDecimal> remaining = new HashMap<>(balances);
        for (Transfer t : transfers) {
            assertThat(t.amount()).isPositive();
            assertThat(t.amount().scale()).isEqualTo(2);
            assertThat(t.fromUserId()).isNotEqualTo(t.toUserId());
            remaining.merge(t.fromUserId(), t.amount(), BigDecimal::add);
            remaining.merge(t.toUserId(), t.amount().negate(), BigDecimal::add);
        }
        assertThat(remaining.values()).allSatisfy(v -> assertThat(v).isEqualByComparingTo("0"));
    }

    @Test
    void noBalancesNeedNoTransfers() {
        assertThat(DebtSimplifier.simplify(Map.of())).isEmpty();
        assertThat(DebtSimplifier.simplify(balances("0", "0.00", "0"))).isEmpty();
    }

    @Test
    void debtorPaysCreditor() {
        assertThat(DebtSimplifier.simplify(balances("-25.50", "25.50")))
                .containsExactly(new Transfer(user(1), user(2), new BigDecimal("25.50")));
    }

    @Test
    void chainCollapsesToOneTransfer() {
        // 1 owes 2 ten, 2 owes 3 ten: 2 nets to zero, so 1 pays 3 directly.
        assertThat(DebtSimplifier.simplify(balances("-10.00", "0.00", "10.00")))
                .containsExactly(new Transfer(user(1), user(3), new BigDecimal("10.00")));
    }

    @Test
    void oneCreditorManyDebtors() {
        Map<UUID, BigDecimal> balances = balances("60.00", "-30.00", "-20.00", "-10.00");

        List<Transfer> transfers = DebtSimplifier.simplify(balances);

        assertThat(transfers).hasSize(3).allSatisfy(t -> assertThat(t.toUserId()).isEqualTo(user(1)));
        assertSettlesEveryone(balances, transfers);
    }

    @Test
    void beatsGreedyWhenAZeroSumSubgroupExists() {
        // Greedy (largest debtor -> largest creditor) needs 5 payments here; 4 is optimal
        // because {-6, +6} settles on its own and {-5, -3, +1, +7} needs 3.
        Map<UUID, BigDecimal> balances = balances("-6.00", "-5.00", "-3.00", "1.00", "6.00", "7.00");

        List<Transfer> transfers = DebtSimplifier.simplify(balances);

        assertThat(transfers).hasSize(4)
                .contains(new Transfer(user(1), user(5), new BigDecimal("6.00")));
        assertSettlesEveryone(balances, transfers);
    }

    @Test
    void handlesCents() {
        Map<UUID, BigDecimal> balances = balances("66.67", "-33.34", "-33.33");

        List<Transfer> transfers = DebtSimplifier.simplify(balances);

        assertThat(transfers).containsExactlyInAnyOrder(
                new Transfer(user(2), user(1), new BigDecimal("33.34")),
                new Transfer(user(3), user(1), new BigDecimal("33.33")));
    }

    @Test
    void resultDoesNotDependOnInputOrder() {
        Map<UUID, BigDecimal> forward = balances("-6", "-5", "-3", "1", "6", "7");
        Map<UUID, BigDecimal> reversed = new LinkedHashMap<>();
        new ArrayList<>(forward.keySet()).reversed().forEach(k -> reversed.put(k, forward.get(k)));

        assertThat(DebtSimplifier.simplify(reversed)).isEqualTo(DebtSimplifier.simplify(forward));
    }

    @RepeatedTest(200)
    void matchesBruteForceMinimumOnRandomGroups(RepetitionInfo repetition) {
        // Seeded per repetition so any failure is reproducible.
        Random random = new Random(repetition.getCurrentRepetition());
        int people = 2 + random.nextInt(8);
        Map<UUID, BigDecimal> balances = new LinkedHashMap<>();
        long total = 0;
        for (int i = 1; i < people; i++) {
            long cents = (random.nextInt(21) - 10) * 100L; // small whole amounts make zero-sum subgroups likely
            balances.put(user(i), BigDecimal.valueOf(cents, 2));
            total += cents;
        }
        balances.put(user(people), BigDecimal.valueOf(-total, 2));

        List<Transfer> transfers = DebtSimplifier.simplify(balances);

        assertSettlesEveryone(balances, transfers);
        assertThat(transfers).hasSize(bruteForceMinimum(balances));
    }

    @Test
    void largeGroupsFallBackToGreedyAndStillSettle() {
        Map<UUID, BigDecimal> balances = new LinkedHashMap<>();
        int people = DebtSimplifier.EXACT_LIMIT + 9;
        for (int i = 1; i < people; i++) {
            balances.put(user(i), BigDecimal.valueOf(i * 137L, 2));
        }
        long total = balances.values().stream().mapToLong(v -> v.movePointRight(2).longValueExact()).sum();
        balances.put(user(people), BigDecimal.valueOf(-total, 2));

        List<Transfer> transfers = DebtSimplifier.simplify(balances);

        assertSettlesEveryone(balances, transfers);
        assertThat(transfers.size()).isLessThanOrEqualTo(people - 1);
    }

    @Test
    void rejectsBalancesThatDoNotSumToZero() {
        assertThatThrownBy(() -> DebtSimplifier.simplify(balances("-10.00", "9.99")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sum to zero");
    }

    @Test
    void rejectsFractionsOfACent() {
        assertThatThrownBy(() -> DebtSimplifier.simplify(balances("-0.005", "0.005")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("whole cents");
    }

    /**
     * Independent oracle: classic backtracking that tries settling the first open balance
     * against every opposite-signed one. Exponential, fine for up to ~9 people.
     */
    private static int bruteForceMinimum(Map<UUID, BigDecimal> balances) {
        long[] cents = balances.values().stream()
                .mapToLong(v -> v.movePointRight(2).longValueExact())
                .filter(c -> c != 0)
                .toArray();
        return search(cents, 0);
    }

    private static int search(long[] cents, int start) {
        while (start < cents.length && cents[start] == 0) {
            start++;
        }
        if (start == cents.length) {
            return 0;
        }
        int best = Integer.MAX_VALUE;
        for (int i = start + 1; i < cents.length; i++) {
            if (Long.signum(cents[i]) == -Long.signum(cents[start])) {
                cents[i] += cents[start];
                best = Math.min(best, 1 + search(cents, start + 1));
                cents[i] -= cents[start];
            }
        }
        return best;
    }
}
