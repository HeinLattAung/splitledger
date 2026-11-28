package com.splitledger.common.idempotency;

import java.time.Duration;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;

/** Registers the real {@link IdempotencyFilter} backed by an in-memory store instead of Redis. */
@TestConfiguration
class IdempotencyTestConfig {

    @Bean
    InMemoryIdempotencyStore inMemoryIdempotencyStore() {
        return new InMemoryIdempotencyStore();
    }

    @Bean
    FilterRegistrationBean<IdempotencyFilter> idempotencyFilter(InMemoryIdempotencyStore store) {
        return IdempotencyConfig.registration(store,
                new IdempotencyProperties(Duration.ofHours(24), Duration.ofMinutes(2)));
    }
}
