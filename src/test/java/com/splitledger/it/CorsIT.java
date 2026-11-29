package com.splitledger.it;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

/** When an allow-list is set, browsers may call the API cross-origin only from those origins. */
@TestPropertySource(properties = "splitledger.cors.allowed-origins=http://localhost:8081")
class CorsIT extends AbstractPostgresIT {

    private ResponseEntity<Void> preflight(String origin) {
        return client().method(HttpMethod.OPTIONS).uri("/api/groups")
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "authorization")
                .retrieve()
                .onStatus(status -> true, (request, response) -> { })
                .toBodilessEntity();
    }

    @Test
    void allowsTheMobileWebPreview() {
        ResponseEntity<Void> response = preflight("http://localhost:8081");

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getHeaders().getAccessControlAllowOrigin()).isEqualTo("http://localhost:8081");
    }

    @Test
    void refusesOtherOrigins() {
        ResponseEntity<Void> response = preflight("https://evil.example");

        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(response.getHeaders().getAccessControlAllowOrigin()).isNull();
    }
}
