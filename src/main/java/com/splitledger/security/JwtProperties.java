package com.splitledger.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT settings bound from {@code splitledger.jwt.*}.
 *
 * @param secret     Base64-encoded HMAC key; must decode to at least 256 bits
 * @param expiration how long an issued token stays valid
 * @param issuer     value written to and required in the {@code iss} claim
 */
@ConfigurationProperties(prefix = "splitledger.jwt")
public record JwtProperties(String secret, Duration expiration, String issuer) {
}
