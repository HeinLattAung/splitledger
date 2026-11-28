package com.splitledger.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = "ueAI5a/riNxqjhOntV9U87BdtABhdxzw9qqBObBcOdWaWLWtnPTTcNc2Z/TZLxRq";
    private static final String OTHER_SECRET = "Zm9vYmFyYmF6cXV4Zm9vYmFyYmF6cXV4Zm9vYmFyYmF6cXV4Zm9vYmFyYmF6cXV4";
    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private final UUID userId = UUID.randomUUID();

    private static JwtService service(String secret, Instant now) {
        return new JwtService(new JwtProperties(secret, Duration.ofHours(1), "splitledger"),
                Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void issuedTokenParsesBackToSameUser() {
        JwtService jwt = service(SECRET, NOW);

        String token = jwt.issueToken(userId, "a@example.com");

        assertThat(jwt.parseToken(token)).contains(new AuthenticatedUser(userId, "a@example.com"));
    }

    @Test
    void tamperedTokenIsRejected() {
        JwtService jwt = service(SECRET, NOW);
        String token = jwt.issueToken(userId, "a@example.com");
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("A") ? "BB" : "AA");

        assertThat(jwt.parseToken(tampered)).isEmpty();
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String foreign = service(OTHER_SECRET, NOW).issueToken(userId, "a@example.com");

        assertThat(service(SECRET, NOW).parseToken(foreign)).isEmpty();
    }

    @Test
    void expiredTokenIsRejected() {
        String token = service(SECRET, NOW).issueToken(userId, "a@example.com");

        assertThat(service(SECRET, NOW.plus(Duration.ofHours(2))).parseToken(token)).isEmpty();
    }

    @Test
    void garbageIsRejected() {
        assertThat(service(SECRET, NOW).parseToken("not-a-jwt")).isEmpty();
    }

    @Test
    void secretShorterThan256BitsIsRefusedAtStartup() {
        assertThatThrownBy(() -> service("c2hvcnQ=", NOW))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("256 bits");
    }
}
