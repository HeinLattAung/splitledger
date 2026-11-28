package com.splitledger.settlement.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.splitledger.settlement.Settlement;
import com.splitledger.user.User;

public record SettlementResponse(UUID id, UUID groupId, Party payer, Party payee, BigDecimal amount,
                                 String currency, LocalDate settlementDate, String note,
                                 UUID createdBy, Instant createdAt) {

    public record Party(UUID userId, String fullName) {
        static Party from(User user) {
            return new Party(user.getId(), user.getDisplayName());
        }
    }

    public static SettlementResponse from(Settlement settlement) {
        return new SettlementResponse(settlement.getId(), settlement.getGroup().getId(),
                Party.from(settlement.getPayer()), Party.from(settlement.getPayee()),
                settlement.getAmount().setScale(2, RoundingMode.HALF_EVEN), settlement.getCurrency(),
                settlement.getSettlementDate(), settlement.getNote(), settlement.getCreatedBy().getId(),
                settlement.getCreatedAt());
    }
}
