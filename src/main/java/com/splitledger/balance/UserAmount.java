package com.splitledger.balance;

import java.math.BigDecimal;
import java.util.UUID;

/** One row of a per-user sum query. */
public record UserAmount(UUID userId, BigDecimal amount) {
}
