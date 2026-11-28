package com.splitledger.common.idempotency;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings bound from {@code splitledger.idempotency.*}.
 *
 * @param ttl     how long a completed response stays replayable
 * @param lockTtl how long an in-flight reservation lives, so a crashed request frees its key
 */
@ConfigurationProperties(prefix = "splitledger.idempotency")
public record IdempotencyProperties(@DefaultValue("24h") Duration ttl, @DefaultValue("2m") Duration lockTtl) {
}
