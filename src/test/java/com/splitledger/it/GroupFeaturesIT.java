package com.splitledger.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * Edit/delete expenses, undo payments, invite links, the activity feed and the API docs,
 * end to end over HTTP against real PostgreSQL.
 */
class GroupFeaturesIT extends AbstractPostgresIT {

    private static BigDecimal money(JsonNode node) {
        return node.decimalValue().setScale(2, RoundingMode.UNNECESSARY);
    }

    private Map<UUID, BigDecimal> balances(UUID groupId, String token) {
        Map<UUID, BigDecimal> result = new HashMap<>();
        get("/api/groups/" + groupId + "/balances", token).body().get("balances")
                .forEach(b -> result.put(UUID.fromString(b.get("userId").asString()), money(b.get("netBalance"))));
        return result;
    }

    private Response createEqualExpense(UUID groupId, TestUser payer, String total) {
        return post("/api/groups/" + groupId + "/expenses", payer.token(), Map.of(
                "description", "Dinner", "totalAmount", new BigDecimal(total), "expenseDate", "2026-11-29",
                "paidByUserId", payer.id(), "splitType", "EQUAL"));
    }

    private static Map<String, Object> exactEdit(long version, TestUser payer, Map<TestUser, String> shares,
                                                 String total) {
        List<Map<String, Object>> splits = new ArrayList<>();
        shares.forEach((user, amount) -> splits.add(Map.of("userId", user.id(), "amount", new BigDecimal(amount))));
        return Map.of("version", version, "description", "Dinner and drinks", "totalAmount", new BigDecimal(total),
                "expenseDate", "2026-11-29", "paidByUserId", payer.id(), "splitType", "EXACT", "splits", splits);
    }

    // --- edit and delete expenses ---

    @Test
    void editingAnExpenseReplacesItsSplitsAndRejectsStaleVersions() {
        TestUser hein = register("Hein");
        TestUser mai = register("Mai");
        UUID groupId = groupWith(hein, mai);
        Response created = createEqualExpense(groupId, hein, "90.00");
        String expensePath = "/api/groups/" + groupId + "/expenses/" + created.body().get("id").asString();
        long version = created.body().get("version").asLong();

        Response edited = put(expensePath, hein.token(), exactEdit(version, hein, Map.of(hein, "20.00", mai, "100.00"), "120.00"));

        assertThat(edited.status()).isEqualTo(200);
        assertThat(edited.body().get("version").asLong()).isGreaterThan(version);
        assertThat(balances(groupId, mai.token())).containsEntry(hein.id(), new BigDecimal("100.00"))
                .containsEntry(mai.id(), new BigDecimal("-100.00"));
        UUID expenseId = UUID.fromString(created.body().get("id").asString());
        assertThat(count("select count(*) from expense_splits where expense_id = ?", expenseId)).isEqualTo(2);
        assertThat(count("select count(*) from outbox_events where aggregate_id = ? and event_type = 'EXPENSE_UPDATED'",
                expenseId)).isEqualTo(1);

        // Reusing the version from before the edit is a conflict, and nothing changes.
        Response stale = put(expensePath, hein.token(), exactEdit(version, hein, Map.of(hein, "60.00", mai, "60.00"), "120.00"));
        assertThat(stale.status()).isEqualTo(409);
        assertThat(balances(groupId, mai.token())).containsEntry(mai.id(), new BigDecimal("-100.00"));

        // Mai neither added nor paid for it, and isn't an owner.
        Response notAllowed = put(expensePath, mai.token(),
                exactEdit(edited.body().get("version").asLong(), hein, Map.of(mai, "120.00"), "120.00"));
        assertThat(notAllowed.status()).isEqualTo(403);
    }

    @Test
    void twoSimultaneousEditsOfTheSameVersionLetExactlyOneWin() throws Exception {
        TestUser hein = register("Hein");
        TestUser mai = register("Mai");
        UUID groupId = groupWith(hein, mai);
        Response created = createEqualExpense(groupId, hein, "50.00");
        String expensePath = "/api/groups/" + groupId + "/expenses/" + created.body().get("id").asString();
        long version = created.body().get("version").asLong();

        // Hein edits from two devices at once, both starting from the same version.
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> a = pool.submit(() -> {
                start.await();
                return put(expensePath, hein.token(), exactEdit(version, hein, Map.of(hein, "50.00"), "50.00")).status();
            });
            Future<Integer> b = pool.submit(() -> {
                start.await();
                return put(expensePath, hein.token(), exactEdit(version, hein, Map.of(mai, "50.00"), "50.00")).status();
            });
            start.countDown();
            assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void deletingAnExpenseRemovesItAndItsSplitsButOnlyForAllowedPeople() {
        TestUser hein = register("Hein");
        TestUser mai = register("Mai");
        TestUser thura = register("Thura");
        UUID groupId = groupWith(hein, mai, thura);
        // Mai adds and pays; Thura is neither the payer, the creator nor an owner.
        Response created = createEqualExpense(groupId, mai, "30.00");
        UUID expenseId = UUID.fromString(created.body().get("id").asString());
        String expensePath = "/api/groups/" + groupId + "/expenses/" + expenseId;

        assertThat(delete(expensePath, thura.token()).status()).isEqualTo(403);
        assertThat(delete(expensePath, hein.token()).status()).isEqualTo(204); // owner

        assertThat(count("select count(*) from expenses where id = ?", expenseId)).isZero();
        assertThat(count("select count(*) from expense_splits where expense_id = ?", expenseId)).isZero();
        assertThat(balances(groupId, mai.token()).values()).allSatisfy(v -> assertThat(v).isEqualByComparingTo("0"));
        assertThat(delete(expensePath, hein.token()).status()).isEqualTo(404);
    }

    // --- undo a payment ---

    @Test
    void undoingAPaymentRestoresTheBalances() {
        TestUser hein = register("Hein");
        TestUser mai = register("Mai");
        TestUser thura = register("Thura");
        UUID groupId = groupWith(hein, mai, thura);
        createEqualExpense(groupId, hein, "60.00"); // Mai and Thura each owe Hein 20.00
        Response payment = post("/api/groups/" + groupId + "/settlements", mai.token(), Map.of(
                "payerId", mai.id(), "payeeId", hein.id(), "amount", new BigDecimal("20.00"),
                "settlementDate", "2026-11-29"));
        assertThat(balances(groupId, hein.token())).containsEntry(mai.id(), new BigDecimal("0.00"));
        String paymentPath = "/api/groups/" + groupId + "/settlements/" + payment.body().get("id").asString();

        assertThat(delete(paymentPath, thura.token()).status()).isEqualTo(403); // not involved
        assertThat(delete(paymentPath, hein.token()).status()).isEqualTo(204);  // the payee

        assertThat(balances(groupId, hein.token())).containsEntry(mai.id(), new BigDecimal("-20.00"))
                .containsEntry(hein.id(), new BigDecimal("40.00"));
        assertThat(get("/api/groups/" + groupId + "/settlements", hein.token()).body()).isEmpty();
    }

    // --- invite links ---

    @Test
    void inviteLinkLetsSomeoneJoinUntilItIsRevoked() {
        TestUser hein = register("Hein");
        TestUser mai = register("Mai");
        TestUser thura = register("Thura");
        TestUser zaw = register("Zaw");
        UUID groupId = groupWith(hein, mai);
        String invitesPath = "/api/groups/" + groupId + "/invites";

        assertThat(post(invitesPath, mai.token(), Map.of()).status()).isEqualTo(403); // members can't

        Response invite = post(invitesPath, hein.token(), Map.of("expiresInDays", 3));
        assertThat(invite.status()).isEqualTo(201);
        String code = invite.body().get("code").asString();
        assertThat(invite.body().get("joinPath").asString()).isEqualTo("/join/" + code);
        // Only the hash is stored.
        assertThat(count("select count(*) from group_invites where code_hash = ?", code)).isZero();
        assertThat(count("select count(*) from group_invites where group_id = ?", groupId)).isEqualTo(1);

        Response preview = get("/api/invites/" + code, thura.token());
        assertThat(preview.status()).isEqualTo(200);
        assertThat(preview.body().get("memberCount").asInt()).isEqualTo(2);
        assertThat(preview.body().get("alreadyMember").asBoolean()).isFalse();
        assertThat(get("/api/groups/" + groupId, thura.token()).status()).isEqualTo(403);

        Response joined = post("/api/invites/" + code + "/accept", thura.token(), Map.of());
        assertThat(joined.status()).isEqualTo(200);
        assertThat(joined.body().get("alreadyMember").asBoolean()).isFalse();
        assertThat(get("/api/groups/" + groupId, thura.token()).status()).isEqualTo(200);
        assertThat(post("/api/invites/" + code + "/accept", thura.token(), Map.of()).body()
                .get("alreadyMember").asBoolean()).isTrue();

        String invitePath = invitesPath + "/" + invite.body().get("id").asString();
        assertThat(delete(invitePath, hein.token()).status()).isEqualTo(204);
        Response afterRevoke = post("/api/invites/" + code + "/accept", zaw.token(), Map.of());
        assertThat(afterRevoke.status()).isEqualTo(404);
        assertThat(afterRevoke.body().get("detail").asString()).isEqualTo("This invite link is invalid or has expired.");
        assertThat(get("/api/invites/not-a-real-code", zaw.token()).status()).isEqualTo(404);
    }

    // --- activity feed ---

    @Test
    void activityFeedListsEverythingNewestFirstWithPaging() {
        TestUser hein = register("Hein");
        TestUser mai = register("Mai");
        UUID groupId = groupWith(hein, mai);               // MEMBER_JOINED (Mai, added by Hein)
        Response expense = createEqualExpense(groupId, hein, "40.00");  // EXPENSE_CREATED
        Response payment = post("/api/groups/" + groupId + "/settlements", mai.token(), Map.of(
                "payerId", mai.id(), "payeeId", hein.id(), "amount", new BigDecimal("20.00"),
                "settlementDate", "2026-11-29"));                         // SETTLEMENT_RECORDED
        delete("/api/groups/" + groupId + "/settlements/" + payment.body().get("id").asString(), mai.token()); // SETTLEMENT_DELETED
        delete("/api/groups/" + groupId + "/expenses/" + expense.body().get("id").asString(), hein.token());   // EXPENSE_DELETED

        String feed = "/api/groups/" + groupId + "/activity";
        JsonNode all = get(feed, mai.token()).body();
        List<String> types = new ArrayList<>();
        all.get("items").forEach(i -> types.add(i.get("type").asString()));
        assertThat(types).containsExactly("EXPENSE_DELETED", "SETTLEMENT_DELETED", "SETTLEMENT_RECORDED",
                "EXPENSE_CREATED", "MEMBER_JOINED");
        JsonNode newest = all.get("items").get(0);
        assertThat(newest.get("actor").get("fullName").asString()).isEqualTo("Hein");
        assertThat(newest.get("data").get("description").asString()).isEqualTo("Dinner");
        assertThat(all.get("nextBefore").isNull()).isTrue();

        // Paging: 2 + 2 + 1, no duplicates, same order.
        List<String> paged = new ArrayList<>();
        String before = null;
        do {
            JsonNode page = get(feed + "?limit=2" + (before == null ? "" : "&before=" + before), mai.token()).body();
            page.get("items").forEach(i -> paged.add(i.get("type").asString()));
            before = page.get("nextBefore").isNull() ? null : page.get("nextBefore").asString();
        } while (before != null);
        assertThat(paged).isEqualTo(types);

        TestUser outsider = register("Outsider");
        assertThat(get(feed, outsider.token()).status()).isEqualTo(403);
    }

    // --- API docs ---

    @Test
    void openApiDocsArePublicAndDescribeTheNewEndpoints() {
        Response spec = client().get().uri("/v3/api-docs")
                .exchange((request, response) -> new Response(response.getStatusCode().value(),
                        response.bodyTo(JsonNode.class)));

        assertThat(spec.status()).isEqualTo(200);
        assertThat(spec.body().get("info").get("title").asString()).isEqualTo("SplitLedger API");
        JsonNode paths = spec.body().get("paths");
        assertThat(paths.has("/api/groups/{groupId}/activity")).isTrue();
        assertThat(paths.has("/api/invites/{code}/accept")).isTrue();
        assertThat(paths.get("/api/groups/{groupId}/expenses/{expenseId}").has("put")).isTrue();
        assertThat(paths.get("/api/groups/{groupId}/settlements/{settlementId}").has("delete")).isTrue();
        assertThat(spec.body().get("components").get("securitySchemes").has("bearerAuth")).isTrue();

        int uiStatus = client().get().uri("/swagger-ui/index.html")
                .exchange((request, response) -> response.getStatusCode().value());
        assertThat(uiStatus).isEqualTo(200);
    }
}
