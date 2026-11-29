package com.splitledger.settlement.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /api/groups/{groupId}/settlements}: {@code payerId} paid {@code payeeId}
 * {@code amount} in the group's currency.
 */
public record CreateSettlementRequest(
        @NotNull UUID payerId,
        @NotNull UUID payeeId,
        @NotNull
        @DecimalMin(value = "0.01", message = "must be at least 0.01")
        @Digits(integer = 15, fraction = 2, message = "must have at most 15 digits before the point and 2 after")
        BigDecimal amount,
        @NotNull LocalDate settlementDate,
        @Size(max = 255) String note) {
}
