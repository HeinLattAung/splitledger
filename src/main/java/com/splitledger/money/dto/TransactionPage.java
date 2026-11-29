package com.splitledger.money.dto;

import java.util.List;
import java.util.UUID;

/** Newest first. Pass {@code nextBefore} back as {@code before} for the next page; null when there is none. */
public record TransactionPage(List<TransactionResponse> items, UUID nextBefore) {
}
