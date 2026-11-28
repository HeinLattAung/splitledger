package com.splitledger.outbox;

import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

/**
 * Writes an outbox row as part of the caller's transaction.
 *
 * <p>{@code Propagation.MANDATORY} makes this fail loudly if called without a transaction,
 * because an outbox row committed separately from its business change defeats the pattern.
 */
@Component
public class OutboxEventRecorder {

    private final OutboxEventRepository repository;
    private final JsonMapper jsonMapper;

    public OutboxEventRecorder(OutboxEventRepository repository, JsonMapper jsonMapper) {
        this.repository = repository;
        this.jsonMapper = jsonMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public OutboxEvent record(OutboxEventType type, UUID aggregateId, Object payload) {
        String json = jsonMapper.writeValueAsString(payload);
        return repository.save(new OutboxEvent(type, aggregateId, json));
    }
}
