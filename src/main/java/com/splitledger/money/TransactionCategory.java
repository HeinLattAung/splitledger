package com.splitledger.money;

import java.util.EnumSet;
import java.util.Set;

import static com.splitledger.money.TransactionType.EXPENSE;
import static com.splitledger.money.TransactionType.INCOME;

/** What a personal transaction was for. Each category belongs to income, expense, or both. */
public enum TransactionCategory {
    // Expenses
    FOOD(EXPENSE),
    TRANSPORT(EXPENSE),
    SHOPPING(EXPENSE),
    BILLS(EXPENSE),
    HOUSING(EXPENSE),
    HEALTH(EXPENSE),
    ENTERTAINMENT(EXPENSE),
    TRAVEL(EXPENSE),
    EDUCATION(EXPENSE),
    // Income
    SALARY(INCOME),
    BUSINESS(INCOME),
    GIFT(INCOME),
    INVESTMENT(INCOME),
    REFUND(INCOME),
    // Either
    OTHER(INCOME, EXPENSE);

    private final Set<TransactionType> types;

    TransactionCategory(TransactionType first, TransactionType... rest) {
        this.types = EnumSet.of(first, rest);
    }

    public boolean allows(TransactionType type) {
        return types.contains(type);
    }
}
