package com.splitledger.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Default publisher: logs each event. Replace it with a real one (Kafka, SNS, webhooks...)
 * by providing another {@link OutboxEventPublisher} bean and removing this class.
 */
@Component
public class LoggingOutboxEventPublisher implements OutboxEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LoggingOutboxEventPublisher.class);

    @Override
    public void publish(OutboxMessage message) {
        log.info("Outbox event {} {} {}:{} (attempt {}) payload={}",
                message.id(), message.eventType(), message.aggregateType(), message.aggregateId(),
                message.attempt(), message.payload());
    }
}
