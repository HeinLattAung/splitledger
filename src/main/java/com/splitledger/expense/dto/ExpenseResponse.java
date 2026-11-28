package com.splitledger.expense.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.splitledger.expense.Expense;
import com.splitledger.expense.ExpenseSplit;
import com.splitledger.expense.SplitCalculator;
import com.splitledger.user.User;

public record ExpenseResponse(UUID id, UUID groupId, String description, BigDecimal totalAmount,
                              String currency, LocalDate expenseDate, Party paidBy, UUID createdBy,
                              Instant createdAt, long version, List<Share> splits) {

    public record Party(UUID userId, String fullName) {
        static Party from(User user) {
            return new Party(user.getId(), user.getDisplayName());
        }
    }

    public record Share(UUID userId, String fullName, BigDecimal amount) {
        static Share from(ExpenseSplit split) {
            return new Share(split.getUser().getId(), split.getUser().getDisplayName(), money(split.getAmount()));
        }
    }

    public static ExpenseResponse from(Expense expense) {
        List<Share> shares = expense.getSplits().stream()
                .map(Share::from)
                // Stable output regardless of database row order: largest share first, then by name.
                .sorted(Comparator.comparing(Share::amount).reversed()
                        .thenComparing(Share::fullName)
                        .thenComparing(Share::userId))
                .toList();
        return new ExpenseResponse(expense.getId(), expense.getGroup().getId(), expense.getDescription(),
                money(expense.getAmount()), expense.getCurrency(), expense.getExpenseDate(),
                Party.from(expense.getPaidBy()), expense.getCreatedBy().getId(), expense.getCreatedAt(),
                expense.getVersion(), shares);
    }

    /** The column is NUMERIC(19, 4); present amounts at the 2 decimals they were written with. */
    private static BigDecimal money(BigDecimal value) {
        return value.setScale(SplitCalculator.SCALE, RoundingMode.HALF_EVEN);
    }
}
