package com.splitledger.balance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Turns net balances into the fewest payments that settle everyone.
 *
 * <h2>Why not just greedy?</h2>
 * Matching the biggest debtor with the biggest creditor never needs more than N-1 payments,
 * but it is not always minimal. For balances -6, -5, -3, +1, +6, +7 greedy needs 5 payments,
 * while 4 are enough: -6 pays +6, and the other four settle among themselves.
 *
 * <h2>Exact algorithm</h2>
 * A group of k people whose balances sum to zero always needs k-1 payments, and greedy achieves that.
 * So the minimum for everyone is {@code N - G}, where G is the largest number of disjoint zero-sum
 * groups the N non-zero balances can be split into. G is found with dynamic programming over
 * subsets (bitmasks): {@code dp[mask]} = max zero-sum groups among the people in {@code mask}.
 * Each group found is then settled with greedy.
 *
 * <p>The subset search is O(2^N * N), so it runs for up to {@value #EXACT_LIMIT} people with
 * non-zero balances (65,536 subsets). Larger groups fall back to plain greedy, which is still
 * correct (everyone ends at zero) and uses at most N-1 payments, just not always the minimum.
 *
 * <p>Work is done in whole cents ({@code long}), so there is no rounding at all, and the output is
 * deterministic: ties are broken by amount and then user id.
 */
public final class DebtSimplifier {

    static final int EXACT_LIMIT = 16;
    private static final int SCALE = 2;

    private DebtSimplifier() {
    }

    /**
     * @param netBalances positive = is owed money, negative = owes money; must sum to exactly zero
     *                    and have at most 2 decimal places
     * @throws IllegalArgumentException if the balances don't sum to zero or aren't whole cents
     */
    public static List<Transfer> simplify(Map<UUID, BigDecimal> netBalances) {
        List<Party> parties = new ArrayList<>();
        long total = 0;
        for (Map.Entry<UUID, BigDecimal> entry : netBalances.entrySet()) {
            long cents = toCents(entry.getKey(), entry.getValue());
            total = Math.addExact(total, cents);
            if (cents != 0) {
                parties.add(new Party(entry.getKey(), cents));
            }
        }
        if (total != 0) {
            throw new IllegalArgumentException("Net balances must sum to zero but sum to "
                    + BigDecimal.valueOf(total, SCALE).toPlainString());
        }
        if (parties.isEmpty()) {
            return List.of();
        }
        parties.sort(Comparator.comparingLong(Party::cents).thenComparing(Party::userId));

        List<List<Party>> groups = parties.size() <= EXACT_LIMIT
                ? maxZeroSumGroups(parties)
                : List.of(parties);

        List<Transfer> transfers = new ArrayList<>();
        for (List<Party> group : groups) {
            settleGreedily(group, transfers);
        }
        return transfers;
    }

    /** Splits the parties into as many disjoint zero-sum groups as possible. */
    private static List<List<Party>> maxZeroSumGroups(List<Party> parties) {
        int n = parties.size();
        int full = (1 << n) - 1;
        long[] sum = new long[1 << n];
        int[] dp = new int[1 << n];

        for (int mask = 1; mask <= full; mask++) {
            int lowest = Integer.numberOfTrailingZeros(mask);
            sum[mask] = sum[mask & (mask - 1)] + parties.get(lowest).cents();
            int best = 0;
            for (int rest = mask; rest != 0; rest &= rest - 1) {
                best = Math.max(best, dp[mask ^ Integer.lowestOneBit(rest)]);
            }
            dp[mask] = best + (sum[mask] == 0 ? 1 : 0);
        }

        // Walk back from the full set, removing one person at a time along an optimal path.
        // Every zero-sum subset met on the way closes a group.
        List<Integer> zeroSumMasks = new ArrayList<>();
        int mask = full;
        while (mask != 0) {
            boolean zero = sum[mask] == 0;
            if (zero) {
                zeroSumMasks.add(mask);
            }
            int target = dp[mask] - (zero ? 1 : 0);
            for (int rest = mask; rest != 0; rest &= rest - 1) {
                int bit = Integer.lowestOneBit(rest);
                if (dp[mask ^ bit] == target) {
                    mask ^= bit;
                    break;
                }
            }
        }

        // zeroSumMasks is a chain of nested sets, largest first; consecutive differences are the groups.
        Collections.reverse(zeroSumMasks);
        List<List<Party>> groups = new ArrayList<>(zeroSumMasks.size());
        int previous = 0;
        for (int zeroSumMask : zeroSumMasks) {
            int groupMask = zeroSumMask & ~previous;
            List<Party> group = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                if ((groupMask & (1 << i)) != 0) {
                    group.add(parties.get(i));
                }
            }
            groups.add(group);
            previous = zeroSumMask;
        }
        return groups;
    }

    /**
     * Largest debtor pays largest creditor until everyone is at zero. Each payment zeroes at
     * least one person and the last zeroes two, so a zero-sum group of k needs at most k-1.
     */
    private static void settleGreedily(List<Party> group, List<Transfer> out) {
        List<Party> debtors = new ArrayList<>();
        List<Party> creditors = new ArrayList<>();
        for (Party party : group) {
            (party.cents() < 0 ? debtors : creditors).add(new Party(party.userId(), Math.abs(party.cents())));
        }
        Comparator<Party> largestFirst = Comparator.comparingLong(Party::cents).reversed()
                .thenComparing(Party::userId);

        while (!debtors.isEmpty() && !creditors.isEmpty()) {
            debtors.sort(largestFirst);
            creditors.sort(largestFirst);
            Party debtor = debtors.getFirst();
            Party creditor = creditors.getFirst();
            long amount = Math.min(debtor.cents(), creditor.cents());

            out.add(new Transfer(debtor.userId(), creditor.userId(), BigDecimal.valueOf(amount, SCALE)));
            replaceOrRemove(debtors, debtor.cents() - amount);
            replaceOrRemove(creditors, creditor.cents() - amount);
        }
    }

    private static void replaceOrRemove(List<Party> sortedParties, long remaining) {
        Party first = sortedParties.removeFirst();
        if (remaining > 0) {
            sortedParties.add(new Party(first.userId(), remaining));
        }
    }

    private static long toCents(UUID userId, BigDecimal amount) {
        if (amount == null) {
            throw new IllegalArgumentException("Balance for " + userId + " is null");
        }
        try {
            return amount.setScale(SCALE, RoundingMode.UNNECESSARY).movePointRight(SCALE).longValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Balance for " + userId + " must be whole cents: " + amount, e);
        }
    }

    private record Party(UUID userId, long cents) {
    }
}
