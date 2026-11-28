package com.splitledger.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Periodically drains the outbox. Each tick processes batches until one comes back short
 * (nothing left) or {@code max-batches-per-poll} is reached, so a backlog is worked through
 * quickly without one tick running forever.
 *
 * <p>Created by {@link OutboxConfig} only when {@code splitledger.outbox.poller.enabled=true}.
 * Safe to run on several app instances at once: see {@link OutboxEventRepository#claimPendingBatch}.
 */
public class OutboxPoller {

    private static final Logger log = LoggerFactory.getLogger(OutboxPoller.class);

    private final OutboxProcessor processor;
    private final OutboxProperties properties;

    public OutboxPoller(OutboxProcessor processor, OutboxProperties properties) {
        this.processor = processor;
        this.properties = properties;
    }

    @Scheduled(initialDelayString = "${splitledger.outbox.poller.initial-delay:PT10S}",
            fixedDelayString = "${splitledger.outbox.poller.interval:PT5S}")
    public void poll() {
        try {
            int total = 0;
            for (int i = 0; i < properties.maxBatchesPerPoll(); i++) {
                int claimed = processor.processBatch();
                total += claimed;
                if (claimed < properties.batchSize()) {
                    break;
                }
            }
            if (total > 0) {
                log.debug("Outbox poll handled {} event(s)", total);
            }
        } catch (RuntimeException e) {
            // e.g. database unavailable: the batch rolled back, events stay PENDING for the next tick.
            log.error("Outbox poll failed; will try again on the next tick", e);
        }
    }
}
