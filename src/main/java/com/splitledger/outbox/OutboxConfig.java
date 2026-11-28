package com.splitledger.outbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableConfigurationProperties(OutboxProperties.class)
public class OutboxConfig {

    /**
     * Scheduling is switched on only together with the poller, so with
     * {@code splitledger.outbox.poller.enabled=false} (or unset) nothing runs in the background.
     */
    @Configuration
    @EnableScheduling
    @ConditionalOnProperty(name = "splitledger.outbox.poller.enabled", havingValue = "true")
    static class PollerConfig {

        @Bean
        OutboxPoller outboxPoller(OutboxProcessor processor, OutboxProperties properties) {
            return new OutboxPoller(processor, properties);
        }
    }
}
