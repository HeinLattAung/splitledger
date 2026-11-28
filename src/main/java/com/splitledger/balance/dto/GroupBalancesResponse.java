package com.splitledger.balance.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * @param balances           every member's net balance: positive = is owed, negative = owes
 * @param suggestedTransfers the fewest payments that would bring every balance to zero
 */
public record GroupBalancesResponse(UUID groupId, String currency, List<MemberBalance> balances,
                                    List<SuggestedTransfer> suggestedTransfers) {

    public record MemberBalance(UUID userId, String fullName, BigDecimal netBalance) {
    }

    public record SuggestedTransfer(UUID fromUserId, String fromName, UUID toUserId, String toName,
                                    BigDecimal amount) {
    }
}
