package com.splitledger.money.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.splitledger.money.TransactionCategory;
import com.splitledger.money.TransactionType;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /api/me/transactions} and {@code PUT /api/me/transactions/{id}}.
 * The amount is in the user's default currency; {@code category} must fit {@code type}.
 */
public record TransactionRequest(
        @NotNull TransactionType type,
        @NotNull
        @DecimalMin(value = "0.01", message = "must be at least 0.01")
        @Digits(integer = 15, fraction = 2, message = "must have at most 15 digits before the point and 2 after")
        BigDecimal amount,
        @NotNull TransactionCategory category,
        @Size(max = 255) String note,
        @NotNull Instant occurredAt) {
}
