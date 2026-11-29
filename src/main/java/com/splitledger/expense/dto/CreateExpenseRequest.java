package com.splitledger.expense.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.splitledger.expense.SplitType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /api/groups/{groupId}/expenses}. The currency is always the group's.
 *
 * @param participantUserIds EQUAL only: who shares the cost; omit or leave empty for all group members
 * @param splits             EXACT only: each participant's amount; must add up to {@code totalAmount}
 */
public record CreateExpenseRequest(
        @NotBlank @Size(max = 255) String description,
        @NotNull
        @DecimalMin(value = "0.01", message = "must be at least 0.01")
        @Digits(integer = 15, fraction = 2, message = "must have at most 15 digits before the point and 2 after")
        BigDecimal totalAmount,
        @NotNull LocalDate expenseDate,
        @NotNull UUID paidByUserId,
        @NotNull SplitType splitType,
        List<@NotNull UUID> participantUserIds,
        List<@Valid @NotNull ExactSplitRequest> splits) {
}
