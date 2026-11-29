package com.splitledger.money.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

import com.splitledger.money.PersonalTransaction;
import com.splitledger.money.TransactionCategory;
import com.splitledger.money.TransactionType;

public record TransactionResponse(UUID id, TransactionType type, BigDecimal amount, String currency,
                                  TransactionCategory category, String note, Instant occurredAt,
                                  Instant createdAt) {

    public static TransactionResponse from(PersonalTransaction t) {
        return new TransactionResponse(t.getId(), t.getType(), t.getAmount().setScale(2, RoundingMode.UNNECESSARY),
                t.getCurrency(), t.getCategory(), t.getNote(), t.getOccurredAt(), t.getCreatedAt());
    }
}
