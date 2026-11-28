package com.splitledger.common.idempotency;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.junit.jupiter.api.Test;

class IdempotencyFingerprintTest {

    private final IdempotencyFilter filter = new IdempotencyFilter(new InMemoryIdempotencyStore(),
            new IdempotencyProperties(Duration.ofHours(24), Duration.ofMinutes(2)));

    private String fp(String path, String body) {
        return filter.fingerprint("POST", path, body.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void keyOrderAndWhitespaceDoNotMatter() {
        assertThat(fp("/api/groups/g/expenses", "{\"a\":1,\"b\":{\"y\":2,\"x\":3}}"))
                .isEqualTo(fp("/api/groups/g/expenses", "{ \"b\" : {\"x\":3, \"y\":2},\n \"a\" : 1 }"));
    }

    @Test
    void differentValuesDiffer() {
        assertThat(fp("/api/groups/g/expenses", "{\"amount\":10.00}"))
                .isNotEqualTo(fp("/api/groups/g/expenses", "{\"amount\":10.01}"));
    }

    @Test
    void decimalsAreComparedExactlyNotAsDoubles() {
        // As doubles these two would be equal; the fingerprint must still tell them apart.
        assertThat(fp("/p", "{\"amount\":0.10000000000000000001}"))
                .isNotEqualTo(fp("/p", "{\"amount\":0.1}"));
    }

    @Test
    void differentEndpointsDiffer() {
        assertThat(fp("/api/groups/g/expenses", "{}")).isNotEqualTo(fp("/api/groups/g/settlements", "{}"));
    }

    @Test
    void nonJsonBodiesFallBackToRawBytes() {
        assertThat(fp("/p", "not json")).isEqualTo(fp("/p", "not json"))
                .isNotEqualTo(fp("/p", "not  json"));
    }
}
