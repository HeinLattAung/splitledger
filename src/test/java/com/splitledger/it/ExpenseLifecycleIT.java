package com.splitledger.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * The whole happy path over real HTTP against real PostgreSQL:
 * register → login → group → members → EQUAL + EXACT expenses → balances and simplified
 * transfers → settlement → balances again → outbox rows.
 */
class ExpenseLifecycleIT extends AbstractPostgresIT {

    /**
     * The client parses JSON numbers as doubles, so 0.00 arrives as 0.0. Normalise to cents;
     * UNNECESSARY makes the test fail loudly if a value ever had more than 2 decimals.
     */
    private static BigDecimal money(JsonNode node) {
        return node.decimalValue().setScale(2, RoundingMode.UNNECESSARY);
    }

    private static Map<String, BigDecimal> balancesByUser(JsonNode body) {
        Map<String, BigDecimal> balances = new HashMap<>();
        body.get("balances").forEach(b -> balances.put(b.get("userId").asString(), money(b.get("netBalance"))));
        return balances;
    }

    private static Map<String, BigDecimal> sharesByUser(JsonNode expense) {
        Map<String, BigDecimal> shares = new HashMap<>();
        expense.get("splits").forEach(s -> shares.put(s.get("userId").asString(), money(s.get("amount"))));
        return shares;
    }

    @Test
    void registerThroughSettlementPersistsEverythingAndWritesPendingOutboxEvents() {
        // 1. Register three users; log one in.
        TestUser alice = register("Alice");
        TestUser bob = register("Bob");
        TestUser carol = register("Carol");
        Response login = post("/api/auth/login", null, Map.of("email", alice.email(), "password", "s3cret-pass"));
        assertThat(login.status()).isEqualTo(200);
        String aliceToken = login.body().get("token").asString();

        // 2. Create a group; the creator is its OWNER.
        Response group = post("/api/groups", aliceToken, Map.of("name", "Lisbon trip", "currency", "EUR"));
        assertThat(group.status()).isEqualTo(201);
        UUID groupId = UUID.fromString(group.body().get("id").asString());
        assertThat(group.body().get("members").get(0).get("role").asString()).isEqualTo("OWNER");
        String base = "/api/groups/" + groupId;

        // 3. Owner adds members; a plain member cannot.
        assertThat(post(base + "/members", aliceToken, Map.of("email", bob.email())).status()).isEqualTo(201);
        assertThat(post(base + "/members", bob.token(), Map.of("email", carol.email())).status()).isEqualTo(403);
        assertThat(post(base + "/members", aliceToken, Map.of("email", carol.email())).status()).isEqualTo(201);

        // 4a. EQUAL: Alice pays 100.00 for three; the leftover cent goes to the payer.
        Response dinner = post(base + "/expenses", aliceToken, Map.of(
                "description", "Dinner", "totalAmount", new BigDecimal("100.00"), "expenseDate", "2026-11-29",
                "paidByUserId", alice.id(), "splitType", "EQUAL"));
        assertThat(dinner.status()).isEqualTo(201);
        assertThat(sharesByUser(dinner.body())).containsExactlyInAnyOrderEntriesOf(Map.of(
                alice.id().toString(), new BigDecimal("33.34"),
                bob.id().toString(), new BigDecimal("33.33"),
                carol.id().toString(), new BigDecimal("33.33")));

        // 4b. EXACT: Bob pays 60.00 split 10 / 20 / 30.
        Response tickets = post(base + "/expenses", bob.token(), Map.of(
                "description", "Tickets", "totalAmount", new BigDecimal("60.00"), "expenseDate", "2026-11-29",
                "paidByUserId", bob.id(), "splitType", "EXACT",
                "splits", List.of(
                        Map.of("userId", alice.id(), "amount", new BigDecimal("10.00")),
                        Map.of("userId", bob.id(), "amount", new BigDecimal("20.00")),
                        Map.of("userId", carol.id(), "amount", new BigDecimal("30.00")))));
        assertThat(tickets.status()).isEqualTo(201);

        // 5. Balances: Alice 100 - 43.34, Bob 60 - 53.33, Carol -63.33; Carol pays both.
        Response balances = get(base + "/balances", carol.token());
        assertThat(balances.status()).isEqualTo(200);
        assertThat(balances.body().get("currency").asString()).isEqualTo("EUR");
        assertThat(balancesByUser(balances.body())).containsExactlyInAnyOrderEntriesOf(Map.of(
                alice.id().toString(), new BigDecimal("56.66"),
                bob.id().toString(), new BigDecimal("6.67"),
                carol.id().toString(), new BigDecimal("-63.33")));
        JsonNode transfers = balances.body().get("suggestedTransfers");
        assertThat(transfers).hasSize(2);
        assertThat(transfers).allSatisfy(t -> assertThat(t.get("fromUserId").asString()).isEqualTo(carol.id().toString()));

        // 6. Carol settles with Alice; only Carol -> Bob 6.67 remains.
        Response settlement = post(base + "/settlements", carol.token(), Map.of(
                "payerId", carol.id(), "payeeId", alice.id(), "amount", new BigDecimal("56.66"),
                "settlementDate", "2026-11-29", "note", "bank transfer"));
        assertThat(settlement.status()).isEqualTo(201);

        Response after = get(base + "/balances", alice.token());
        assertThat(balancesByUser(after.body())).containsExactlyInAnyOrderEntriesOf(Map.of(
                alice.id().toString(), new BigDecimal("0.00"),
                bob.id().toString(), new BigDecimal("6.67"),
                carol.id().toString(), new BigDecimal("-6.67")));
        JsonNode remaining = after.body().get("suggestedTransfers");
        assertThat(remaining).hasSize(1);
        assertThat(remaining.get(0).get("toUserId").asString()).isEqualTo(bob.id().toString());
        assertThat(remaining.get(0).get("amount").decimalValue()).isEqualByComparingTo("6.67");

        Response settlements = get(base + "/settlements", bob.token());
        assertThat(settlements.body()).hasSize(1);

        // 7. Database: rows really committed, splits add up exactly.
        UUID dinnerId = UUID.fromString(dinner.body().get("id").asString());
        UUID ticketsId = UUID.fromString(tickets.body().get("id").asString());
        UUID settlementId = UUID.fromString(settlement.body().get("id").asString());
        assertThat(count("select count(*) from expenses where group_id = ?", groupId)).isEqualTo(2);
        assertThat(count("select count(*) from expense_splits where expense_id in (?, ?)", dinnerId, ticketsId))
                .isEqualTo(6);
        assertThat(count("""
                select count(*) from expenses e
                where e.group_id = ? and e.amount <> (select sum(s.amount) from expense_splits s where s.expense_id = e.id)
                """, groupId)).isZero();
        assertThat(count("select count(*) from settlements where id = ? and currency = 'EUR'", settlementId))
                .isEqualTo(1);

        // 8. Outbox: one PENDING event per write, payload is the API response as JSONB.
        List<Map<String, Object>> events = jdbc.queryForList("""
                select aggregate_type, aggregate_id, event_type, status, retry_count, processed_at,
                       payload->>'id' as payload_id, payload->>'totalAmount' as payload_total
                from outbox_events where aggregate_id in (?, ?, ?)
                order by created_at""", dinnerId, ticketsId, settlementId);
        assertThat(events).extracting(e -> e.get("event_type"))
                .containsExactly("EXPENSE_CREATED", "EXPENSE_CREATED", "SETTLEMENT_RECORDED");
        assertThat(events).allSatisfy(e -> {
            assertThat(e.get("status")).isEqualTo("PENDING");
            assertThat(e.get("retry_count")).isEqualTo(0);
            assertThat(e.get("processed_at")).isNull();
            assertThat(e.get("payload_id")).isEqualTo(e.get("aggregate_id").toString());
        });
        assertThat(events.get(0).get("aggregate_type")).isEqualTo("EXPENSE");
        assertThat(events.get(0).get("payload_total")).isEqualTo("100.00");
        assertThat(events.get(2).get("aggregate_type")).isEqualTo("SETTLEMENT");
    }

    @Test
    void outsiderIsForbiddenAndLeavesNoTrace() {
        TestUser owner = register("Owner");
        TestUser outsider = register("Outsider");
        UUID groupId = groupWith(owner);
        String base = "/api/groups/" + groupId;
        long outboxBefore = count("select count(*) from outbox_events");

        assertThat(get(base, outsider.token()).status()).isEqualTo(403);
        assertThat(get(base + "/balances", outsider.token()).status()).isEqualTo(403);
        assertThat(get(base + "/expenses", outsider.token()).status()).isEqualTo(403);
        assertThat(post(base + "/expenses", outsider.token(), Map.of(
                "description", "Sneaky", "totalAmount", new BigDecimal("5.00"), "expenseDate", "2026-11-29",
                "paidByUserId", outsider.id(), "splitType", "EQUAL")).status()).isEqualTo(403);
        assertThat(post(base + "/settlements", outsider.token(), Map.of(
                "payerId", outsider.id(), "payeeId", owner.id(), "amount", new BigDecimal("5.00"),
                "settlementDate", "2026-11-29")).status()).isEqualTo(403);

        assertThat(count("select count(*) from expenses where group_id = ?", groupId)).isZero();
        assertThat(count("select count(*) from settlements where group_id = ?", groupId)).isZero();
        assertThat(count("select count(*) from outbox_events")).isEqualTo(outboxBefore);
    }
}
