package com.splitledger.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Validation errors read naturally after the field's name, and bad values point at their field. */
class ValidationMessagesIT extends AbstractPostgresIT {

    @Test
    void registrationErrorsAreWrittenForPeople() {
        Response response = post("/api/auth/register", null, Map.of(
                "email", "not-an-email", "password", "short", "fullName", " ", "defaultCurrency", "EUR"));

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().get("errors").get("email").asString()).isEqualTo("isn't a valid email address");
        assertThat(response.body().get("errors").get("password").asString()).isEqualTo("must be 8 to 72 characters");
        assertThat(response.body().get("errors").get("fullName").asString()).isEqualTo("is required");
    }

    @Test
    void anImpossibleDateIsAFieldErrorAndHugeAmountsGetTheRightMessage() {
        TestUser hein = register("Hein");
        java.util.UUID groupId = groupWith(hein);

        Response badDate = post("/api/groups/" + groupId + "/expenses", hein.token(), Map.of(
                "description", "Dinner", "totalAmount", new BigDecimal("10.00"), "expenseDate", "2026-02-30",
                "paidByUserId", hein.id(), "splitType", "EQUAL"));
        assertThat(badDate.status()).isEqualTo(400);
        assertThat(badDate.body().get("errors").get("expenseDate").asString()).isEqualTo("isn't a valid value");

        Response huge = post("/api/groups/" + groupId + "/expenses", hein.token(), Map.of(
                "description", "Dinner", "totalAmount", new BigDecimal("10000000000000000"), "expenseDate", "2026-11-29",
                "paidByUserId", hein.id(), "splitType", "EQUAL"));
        assertThat(huge.body().get("errors").get("totalAmount").asString())
                .isEqualTo("must have at most 15 digits before the point and 2 after");

        Response longName = post("/api/groups", hein.token(), Map.of("name", "x".repeat(101)));
        assertThat(longName.body().get("errors").get("name").asString()).isEqualTo("can be at most 100 characters");
    }
}
