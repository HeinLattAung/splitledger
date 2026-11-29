package com.splitledger.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

/** Editing your own profile over HTTP against real PostgreSQL. */
class ProfileIT extends AbstractPostgresIT {

    @Test
    void updatesTheProfileAndSigningInUsesTheNewEmailAndPassword() {
        TestUser hein = register("Hein");
        String newEmail = "hein-" + System.nanoTime() + "@example.com";

        Response updated = put("/api/me", hein.token(), Map.of("fullName", "Hein Latt Aung", "email", newEmail.toUpperCase(),
                "defaultCurrency", "THB", "currentPassword", "s3cret-pass"));

        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.body().get("user").get("email").asString()).isEqualTo(newEmail);
        String token = updated.body().get("token").asString();
        Response me = get("/api/me", token);
        assertThat(me.body().get("fullName").asString()).isEqualTo("Hein Latt Aung");
        assertThat(me.body().get("defaultCurrency").asString()).isEqualTo("THB");

        Response wrong = put("/api/me/password", token, Map.of("currentPassword", "not-it", "newPassword", "brand-new-pass"));
        assertThat(wrong.status()).isEqualTo(400);
        assertThat(wrong.body().get("errors").get("currentPassword").asString()).isEqualTo("is incorrect");

        assertThat(put("/api/me/password", token, Map.of("currentPassword", "s3cret-pass", "newPassword", "brand-new-pass"))
                .status()).isEqualTo(204);
        assertThat(post("/api/auth/login", null, Map.of("email", newEmail, "password", "s3cret-pass")).status()).isEqualTo(401);
        assertThat(post("/api/auth/login", null, Map.of("email", newEmail, "password", "brand-new-pass")).status()).isEqualTo(200);
    }

    @Test
    void refusesAnEmailAnotherAccountUses() {
        TestUser hein = register("Hein");
        TestUser mai = register("Mai");

        Response response = put("/api/me", hein.token(), Map.of("fullName", "Hein", "email", mai.email(),
                "defaultCurrency", "USD", "currentPassword", "s3cret-pass"));

        assertThat(response.status()).isEqualTo(409);
    }
}
