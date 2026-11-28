package com.splitledger.outbox;

import java.time.Instant;
import java.util.UUID;

/**
 * What a publisher receives: an immutable view of an outbox row. {@code id} is stable across
 * retries, so consumers can use it to drop duplicates (delivery is at-least-once).
 */
public record OutboxMessage(UUID id, String aggregateType, UUID aggregateId, String eventType,
                            String payload, int attempt, Instant createdAt) {

    static OutboxMessage from(OutboxEvent event) {
        return new OutboxMessage(event.getId(), event.getAggregateType(), event.getAggregateId(),
                event.getEventType(), event.getPayload(), event.getRetryCount() + 1, event.getCreatedAt());
    }
}
