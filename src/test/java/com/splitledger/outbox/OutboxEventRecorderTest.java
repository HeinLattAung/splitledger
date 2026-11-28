package com.splitledger.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class OutboxEventRecorderTest {

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final OutboxEventRecorder recorder = new OutboxEventRecorder(repository, jsonMapper);

    record SamplePayload(UUID id, BigDecimal amount, LocalDate date) {
    }

    @Test
    void savesPendingEventWithJsonPayload() {
        when(repository.save(any(OutboxEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        UUID expenseId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        OutboxEvent event = recorder.record(OutboxEventType.EXPENSE_CREATED, groupId, actorId, expenseId,
                new SamplePayload(expenseId, new BigDecimal("33.34"), LocalDate.of(2026, 11, 29)));

        assertThat(event.getGroupId()).isEqualTo(groupId);
        assertThat(event.getActorId()).isEqualTo(actorId);
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getRetryCount()).isZero();
        assertThat(event.getAggregateType()).isEqualTo("EXPENSE");
        assertThat(event.getAggregateId()).isEqualTo(expenseId);
        assertThat(event.getEventType()).isEqualTo("EXPENSE_CREATED");

        JsonNode payload = jsonMapper.readTree(event.getPayload());
        assertThat(payload.get("id").asString()).isEqualTo(expenseId.toString());
        assertThat(payload.get("amount").decimalValue()).isEqualByComparingTo("33.34");
        assertThat(payload.get("date").asString()).isEqualTo("2026-11-29");
    }

    @Test
    void settlementEventsUseTheSettlementAggregate() {
        when(repository.save(any(OutboxEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        OutboxEvent event = recorder.record(OutboxEventType.SETTLEMENT_RECORDED, UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), "{}");

        assertThat(event.getAggregateType()).isEqualTo("SETTLEMENT");
        assertThat(event.getEventType()).isEqualTo("SETTLEMENT_RECORDED");
    }

    @Test
    void refusesToRunOutsideTheCallersTransaction() throws NoSuchMethodException {
        Method record = OutboxEventRecorder.class.getMethod("record", OutboxEventType.class, UUID.class,
                UUID.class, UUID.class, Object.class);

        assertThat(record.getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.MANDATORY);
    }
}
