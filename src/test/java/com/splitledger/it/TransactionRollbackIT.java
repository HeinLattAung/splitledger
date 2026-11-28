package com.splitledger.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

import com.splitledger.outbox.OutboxEvent;
import com.splitledger.outbox.OutboxEventRecorder;
import com.splitledger.outbox.OutboxEventRepository;
import com.splitledger.outbox.OutboxEventType;

/**
 * Proves the write endpoints are all-or-nothing against a real database. The outbox insert is the
 * last statement in each transaction, after the expense/settlement rows have already been flushed
 * to PostgreSQL. Making that insert violate a real column constraint must roll back everything.
 *
 * <p>The spy only changes this one bean for this test class; production code is untouched.
 */
class TransactionRollbackIT extends AbstractPostgresIT {

    /** The transactional proxy; requests go through it, so MANDATORY still joins the caller's transaction. */
    @MockitoSpyBean
    private OutboxEventRecorder outboxRecorder;

    @Autowired
    private OutboxEventRepository outboxRepository;

    /**
     * The Mockito spy sits behind the transaction proxy. Stubbing must target the spy itself:
     * stubbing through the proxy would run the MANDATORY check outside any transaction.
     * Spring resets the spy after every test, so stubs never leak between tests.
     */
    private OutboxEventRecorder spy() {
        return AopTestUtils.getUltimateTargetObject(outboxRecorder);
    }

    /** Writes an outbox row whose event_type exceeds VARCHAR(50), so PostgreSQL rejects the INSERT. */
    private void makeOutboxInsertViolateAConstraint() {
        doAnswer(invocation -> {
            OutboxEvent event = new OutboxEvent(invocation.getArgument(0), invocation.getArgument(1),
                    invocation.getArgument(2), invocation.getArgument(3), "{}");
            ReflectionTestUtils.setField(event, "eventType", "X".repeat(60));
            return outboxRepository.saveAndFlush(event);
        }).when(spy()).record(any(OutboxEventType.class), any(UUID.class), any(UUID.class), any(UUID.class), any());
    }

    @Test
    void expenseAndSplitsRollBackWhenTheOutboxInsertFailsInTheSameTransaction() {
        TestUser alice = register("Alice");
        TestUser bob = register("Bob");
        UUID groupId = groupWith(alice, bob);
        long outboxBefore = count("select count(*) from outbox_events");
        long splitsBefore = count("select count(*) from expense_splits");
        makeOutboxInsertViolateAConstraint();

        Response response = post("/api/groups/" + groupId + "/expenses", alice.token(), Map.of(
                "description", "Doomed", "totalAmount", new BigDecimal("50.00"), "expenseDate", "2026-11-29",
                "paidByUserId", alice.id(), "splitType", "EQUAL"));

        // GlobalExceptionHandler maps the DataIntegrityViolationException to 409.
        assertThat(response.status()).isEqualTo(409);
        assertThat(response.body().get("status").asInt()).isEqualTo(409);
        assertThat(count("select count(*) from expenses where group_id = ?", groupId)).isZero();
        assertThat(count("select count(*) from expense_splits")).isEqualTo(splitsBefore);
        assertThat(count("select count(*) from outbox_events")).isEqualTo(outboxBefore);
    }

    @Test
    void settlementRollsBackWhenTheOutboxInsertFailsInTheSameTransaction() {
        TestUser alice = register("Alice");
        TestUser bob = register("Bob");
        UUID groupId = groupWith(alice, bob);
        long outboxBefore = count("select count(*) from outbox_events");
        makeOutboxInsertViolateAConstraint();

        Response response = post("/api/groups/" + groupId + "/settlements", bob.token(), Map.of(
                "payerId", bob.id(), "payeeId", alice.id(), "amount", new BigDecimal("20.00"),
                "settlementDate", "2026-11-29"));

        assertThat(response.status()).isEqualTo(409);
        assertThat(count("select count(*) from settlements where group_id = ?", groupId)).isZero();
        assertThat(count("select count(*) from outbox_events")).isEqualTo(outboxBefore);
    }

    @Test
    void aFailureAfterTheWritesAlsoRollsBack() {
        TestUser alice = register("Alice");
        UUID groupId = groupWith(alice);
        doAnswer(invocation -> {
            invocation.callRealMethod(); // the outbox row is written...
            throw new IllegalStateException("simulated crash after all inserts"); // ...then the method fails
        }).when(spy()).record(any(OutboxEventType.class), any(UUID.class), any(UUID.class), any(UUID.class), any());
        long outboxBefore = count("select count(*) from outbox_events");

        Response response = post("/api/groups/" + groupId + "/expenses", alice.token(), Map.of(
                "description", "Doomed too", "totalAmount", new BigDecimal("12.00"), "expenseDate", "2026-11-29",
                "paidByUserId", alice.id(), "splitType", "EQUAL"));

        assertThat(response.status()).isEqualTo(500);
        assertThat(count("select count(*) from expenses where group_id = ?", groupId)).isZero();
        assertThat(count("select count(*) from outbox_events")).isEqualTo(outboxBefore);
    }

    @Test
    void theSameRequestSucceedsOnceTheFaultIsGone() {
        TestUser alice = register("Alice");
        UUID groupId = groupWith(alice);

        Response response = post("/api/groups/" + groupId + "/expenses", alice.token(), Map.of(
                "description", "Fine", "totalAmount", new BigDecimal("12.00"), "expenseDate", "2026-11-29",
                "paidByUserId", alice.id(), "splitType", "EQUAL"));

        assertThat(response.status()).isEqualTo(201);
        UUID expenseId = UUID.fromString(response.body().get("id").asString());
        assertThat(count("select count(*) from expenses where id = ?", expenseId)).isEqualTo(1);
        assertThat(count("select count(*) from outbox_events where aggregate_id = ? and status = 'PENDING'",
                expenseId)).isEqualTo(1);
    }
}
