package com.splitledger.common.idempotency;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Wires the Redis store and registers {@link IdempotencyFilter}. Being a plain
 * {@code @Configuration}, it is not part of {@code @WebMvcTest} slices, so controller
 * tests never need Redis; idempotency tests import {@link #registration} with an in-memory store.
 */
@Configuration
@EnableConfigurationProperties(IdempotencyProperties.class)
public class IdempotencyConfig {

    /** After Spring Security's filter chain (order -100), so the authenticated user is known. */
    static final int FILTER_ORDER = -50;

    @Bean
    IdempotencyStore idempotencyStore(StringRedisTemplate redis) {
        return new RedisIdempotencyStore(redis);
    }

    @Bean
    FilterRegistrationBean<IdempotencyFilter> idempotencyFilter(IdempotencyStore store,
                                                                IdempotencyProperties properties) {
        return registration(store, properties);
    }

    public static FilterRegistrationBean<IdempotencyFilter> registration(IdempotencyStore store,
                                                                         IdempotencyProperties properties) {
        FilterRegistrationBean<IdempotencyFilter> registration =
                new FilterRegistrationBean<>(new IdempotencyFilter(store, properties));
        registration.addUrlPatterns("/api/groups/*");
        registration.setOrder(FILTER_ORDER);
        registration.setName("idempotencyFilter");
        return registration;
    }
}
