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
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code PUT /api/groups/{groupId}/expenses/{expenseId}}: the full new state of the
 * expense (same rules as creating one) plus the {@code version} the client last saw.
 *
 * @param version the expense's {@code version} from the last read; if someone changed it
 *                since, the update is rejected with 409 instead of overwriting their change
 */
public record UpdateExpenseRequest(
        @NotNull @PositiveOrZero Long version,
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
