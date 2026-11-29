package com.splitledger.money.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.splitledger.money.TransactionCategory;
import com.splitledger.money.TransactionType;

/**
 * Totals for a period ({@code from} inclusive, {@code to} exclusive; null means unbounded), plus the
 * all-time {@code balance} (income minus expenses). Categories are sorted biggest first.
 */
public record MoneySummary(String currency, Instant from, Instant to, BigDecimal income, BigDecimal expense,
                           BigDecimal net, BigDecimal balance, long count, List<CategoryTotal> categories) {

    public record CategoryTotal(TransactionType type, TransactionCategory category, BigDecimal amount, long count) {
    }
}
