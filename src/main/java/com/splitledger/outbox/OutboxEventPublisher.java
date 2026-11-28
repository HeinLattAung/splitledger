package com.splitledger.outbox;

/**
 * Sends one outbox event to wherever it needs to go (a message broker, a webhook, an email
 * service...). Return normally on success; throw to have the poller retry it later.
 *
 * <p>Implementations must not join the poller's database transaction: a publisher that marks
 * it rollback-only would undo the status updates for the whole batch.
 */
public interface OutboxEventPublisher {

    void publish(OutboxMessage message) throws Exception;
}
