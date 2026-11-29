package com.splitledger.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/** The personal money manager over HTTP against real PostgreSQL: entries, filters, paging and summaries. */
class MoneyIT extends AbstractPostgresIT {

    private static final String PATH = "/api/me/transactions";

    private static BigDecimal money(JsonNode node) {
        return node.decimalValue().setScale(2, RoundingMode.UNNECESSARY);
    }

    private Response add(TestUser user, String type, String amount, String category, String note, String when) {
        Map<String, Object> body = new HashMap<>();
        body.put("type", type);
        body.put("amount", new BigDecimal(amount));
        body.put("category", category);
        body.put("note", note);
        body.put("occurredAt", when);
        return post(PATH, user.token(), body);
    }

    private static List<String> notes(Response page) {
        List<String> notes = new ArrayList<>();
        page.body().get("items").forEach(item -> notes.add(item.get("note").asString()));
        return notes;
    }

    @Test
    void recordsIncomeAndExpensesAndSummarisesThem() {
        TestUser hein = register("Hein");
        Response salary = add(hein, "INCOME", "2500.00", "SALARY", "November salary", "2026-11-01T09:00:00Z");
        add(hein, "EXPENSE", "820.00", "HOUSING", "Rent", "2026-11-02T10:00:00Z");
        add(hein, "EXPENSE", "45.50", "FOOD", "Groceries", "2026-11-10T18:30:00Z");
        add(hein, "EXPENSE", "12.25", "FOOD", "Lunch", "2026-11-11T12:15:00Z");
        add(hein, "EXPENSE", "60.00", "TRANSPORT", "Train pass", "2026-10-28T08:00:00Z");

        assertThat(salary.status()).isEqualTo(201);
        assertThat(salary.body().get("currency").asString()).isEqualTo("USD");
        assertThat(money(salary.body().get("amount"))).isEqualByComparingTo("2500.00");

        // November only; the balance still counts everything.
        JsonNode november = get(PATH + "/summary?from=2026-11-01T00:00:00Z&to=2026-12-01T00:00:00Z", hein.token()).body();
        assertThat(money(november.get("income"))).isEqualByComparingTo("2500.00");
        assertThat(money(november.get("expense"))).isEqualByComparingTo("877.75");
        assertThat(money(november.get("net"))).isEqualByComparingTo("1622.25");
        assertThat(money(november.get("balance"))).isEqualByComparingTo("1562.25");
        assertThat(november.get("count").asLong()).isEqualTo(4);
        JsonNode biggestExpense = november.get("categories").get(1);
        assertThat(biggestExpense.get("category").asString()).isEqualTo("HOUSING");
        JsonNode food = november.get("categories").get(2);
        assertThat(food.get("category").asString()).isEqualTo("FOOD");
        assertThat(money(food.get("amount"))).isEqualByComparingTo("57.75");
        assertThat(food.get("count").asLong()).isEqualTo(2);
    }

    @Test
    void filtersSearchesAndPagesNewestFirst() {
        TestUser hein = register("Hein");
        add(hein, "INCOME", "100.00", "GIFT", "Birthday gift", "2026-11-05T10:00:00Z");
        add(hein, "EXPENSE", "8.00", "FOOD", "Coffee with Mai", "2026-11-06T10:00:00Z");
        add(hein, "EXPENSE", "30.00", "FOOD", "Dinner", "2026-11-07T10:00:00Z");
        add(hein, "EXPENSE", "15.00", "ENTERTAINMENT", "Cinema 100% fun", "2026-11-08T10:00:00Z");

        assertThat(notes(get(PATH, hein.token())))
                .containsExactly("Cinema 100% fun", "Dinner", "Coffee with Mai", "Birthday gift");
        assertThat(notes(get(PATH + "?type=EXPENSE&category=FOOD", hein.token()))).containsExactly("Dinner", "Coffee with Mai");
        assertThat(notes(get(PATH + "?q=MAI", hein.token()))).containsExactly("Coffee with Mai");
        // A literal % in the search doesn't act as a wildcard.
        assertThat(notes(get(PATH + "?q=100%", hein.token()))).containsExactly("Cinema 100% fun");
        assertThat(notes(get(PATH + "?from=2026-11-06T00:00:00Z&to=2026-11-08T00:00:00Z", hein.token())))
                .containsExactly("Dinner", "Coffee with Mai");

        Response first = get(PATH + "?limit=3", hein.token());
        assertThat(notes(first)).containsExactly("Cinema 100% fun", "Dinner", "Coffee with Mai");
        String before = first.body().get("nextBefore").asString();
        Response second = get(PATH + "?limit=3&before=" + before, hein.token());
        assertThat(notes(second)).containsExactly("Birthday gift");
        assertThat(second.body().get("nextBefore").isNull()).isTrue();
    }

    @Test
    void entriesCanBeEditedAndDeletedOnlyByTheirOwner() {
        TestUser hein = register("Hein");
        TestUser mai = register("Mai");
        String id = add(hein, "EXPENSE", "20.00", "FOOD", "Lunch", "2026-11-10T12:00:00Z").body().get("id").asString();

        Response edited = put(PATH + "/" + id, hein.token(), Map.of("type", "EXPENSE", "amount", new BigDecimal("22.40"),
                "category", "FOOD", "note", "  Lunch and dessert  ", "occurredAt", "2026-11-10T12:30:00Z"));
        assertThat(edited.status()).isEqualTo(200);
        assertThat(money(edited.body().get("amount"))).isEqualByComparingTo("22.40");
        assertThat(edited.body().get("note").asString()).isEqualTo("Lunch and dessert");

        // Someone else's entry looks exactly like one that doesn't exist.
        assertThat(put(PATH + "/" + id, mai.token(), Map.of("type", "EXPENSE", "amount", new BigDecimal("1.00"),
                "category", "FOOD", "occurredAt", "2026-11-10T12:30:00Z")).status()).isEqualTo(404);
        assertThat(delete(PATH + "/" + id, mai.token()).status()).isEqualTo(404);
        assertThat(get(PATH, mai.token()).body().get("items")).isEmpty();

        assertThat(delete(PATH + "/" + id, hein.token()).status()).isEqualTo(204);
        assertThat(get(PATH, hein.token()).body().get("items")).isEmpty();
    }

    @Test
    void rejectsACategoryThatDoesNotFitTheType() {
        TestUser hein = register("Hein");

        Response response = add(hein, "INCOME", "10.00", "FOOD", null, "2026-11-10T12:00:00Z");

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().get("title").asString()).isEqualTo("Invalid transaction");
        assertThat(count("select count(*) from personal_transactions where user_id = ?", hein.id())).isZero();
    }
}
