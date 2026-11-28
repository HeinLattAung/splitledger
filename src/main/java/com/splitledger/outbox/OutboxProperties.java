package com.splitledger.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings bound from {@code splitledger.outbox.*}. The poll interval and the on/off switch
 * are read directly by {@link OutboxPoller}'s annotations.
 *
 * @param batchSize         rows claimed per transaction
 * @param maxRetries        failed attempts before an event is marked FAILED
 * @param maxBatchesPerPoll how many full batches one poll may drain before waiting for the next tick
 */
@ConfigurationProperties(prefix = "splitledger.outbox")
public record OutboxProperties(@DefaultValue("50") int batchSize,
                               @DefaultValue("5") int maxRetries,
                               @DefaultValue("10") int maxBatchesPerPoll) {

    public OutboxProperties {
        if (batchSize < 1 || maxRetries < 1 || maxBatchesPerPoll < 1) {
            throw new IllegalArgumentException("splitledger.outbox batch-size, max-retries and "
                    + "max-batches-per-poll must all be at least 1");
        }
    }
}
