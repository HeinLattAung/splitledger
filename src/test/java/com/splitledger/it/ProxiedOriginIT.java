package com.splitledger.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * The web app's proxies (Vite locally, Vercel live) forward the page's Origin header. With the default
 * settings that must not make the API refuse the request.
 */
class ProxiedOriginIT extends AbstractPostgresIT {

    @Test
    void acceptsRequestsForwardedWithTheWebAppsOrigin() {
        int status = client().post().uri("/api/auth/register")
                .header("Origin", "https://splitledger-kohl.vercel.app")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "proxied-" + System.nanoTime() + "@example.com", "password", "s3cret-pass",
                        "fullName", "Proxied", "defaultCurrency", "EUR"))
                .retrieve()
                .onStatus(s -> true, (request, response) -> { })
                .toBodilessEntity()
                .getStatusCode().value();

        assertThat(status).isEqualTo(201);
    }
}
