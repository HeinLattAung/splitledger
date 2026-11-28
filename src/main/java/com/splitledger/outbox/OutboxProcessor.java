package com.splitledger.outbox;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Processes one batch of outbox events in one transaction:
 * claim (locks the rows) → publish each → record the outcome → commit (releases the locks).
 */
@Component
public class OutboxProcessor {

    private static final Logger log = LoggerFactory.getLogger(OutboxProcessor.class);

    private final OutboxEventRepository repository;
    private final OutboxEventPublisher publisher;
    private final OutboxProperties properties;
    private final Clock clock;

    @Autowired
    public OutboxProcessor(OutboxEventRepository repository, OutboxEventPublisher publisher,
                           OutboxProperties properties) {
        this(repository, publisher, properties, Clock.systemUTC());
    }

    OutboxProcessor(OutboxEventRepository repository, OutboxEventPublisher publisher,
                    OutboxProperties properties, Clock clock) {
        this.repository = repository;
        this.publisher = publisher;
        this.properties = properties;
        this.clock = clock;
    }

    /** @return how many events were claimed (a full batch means more may be waiting) */
    @Transactional
    public int processBatch() {
        List<OutboxEvent> batch = repository.claimPendingBatch(properties.batchSize());
        for (OutboxEvent event : batch) {
            process(event);
        }
        // Status changes are flushed when the transaction commits, which also releases the row locks.
        return batch.size();
    }

    private void process(OutboxEvent event) {
        try {
            publisher.publish(OutboxMessage.from(event));
            event.markProcessed(Instant.now(clock));
        } catch (Exception e) {
            // One bad event must not block the rest of the batch.
            event.markAttemptFailed(e.getClass().getSimpleName() + ": " + e.getMessage(), properties.maxRetries());
            if (event.getStatus() == OutboxStatus.FAILED) {
                log.error("Outbox event {} ({}) FAILED after {} attempts; giving up",
                        event.getId(), event.getEventType(), event.getRetryCount(), e);
            } else {
                log.warn("Outbox event {} ({}) attempt {} of {} failed; will retry: {}",
                        event.getId(), event.getEventType(), event.getRetryCount(), properties.maxRetries(),
                        e.getMessage());
            }
        }
    }
}
