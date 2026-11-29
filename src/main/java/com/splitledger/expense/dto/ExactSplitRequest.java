package com.splitledger.expense.dto;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/** One participant's share in an EXACT split. */
public record ExactSplitRequest(
        @NotNull UUID userId,
        @NotNull
        @DecimalMin(value = "0.00", message = "must not be negative")
        @Digits(integer = 15, fraction = 2, message = "must have at most 15 digits before the point and 2 after")
        BigDecimal amount) {
}
