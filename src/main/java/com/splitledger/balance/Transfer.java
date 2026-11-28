package com.splitledger.balance;

import java.math.BigDecimal;
import java.util.UUID;

/** A suggested payment: {@code fromUserId} should pay {@code toUserId} {@code amount}. */
public record Transfer(UUID fromUserId, UUID toUserId, BigDecimal amount) {
}
