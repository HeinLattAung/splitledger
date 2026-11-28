package com.splitledger.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class OutboxProcessorTest {

    private static final Instant NOW = Instant.parse("2026-11-29T10:00:00Z");
    private static final int MAX_RETRIES = 3;

    private OutboxEventRepository repository;
    private OutboxEventPublisher publisher;
    private OutboxProcessor processor;

    @BeforeEach
    void setUp() {
        repository = mock(OutboxEventRepository.class);
        publisher = mock(OutboxEventPublisher.class);
        processor = new OutboxProcessor(repository, publisher, new OutboxProperties(10, MAX_RETRIES, 5),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static OutboxEvent pending(OutboxEventType type) {
        OutboxEvent event = new OutboxEvent(type, UUID.randomUUID(), "{\"id\":\"x\"}");
        ReflectionTestUtils.setField(event, "id", UUID.randomUUID());
        return event;
    }

    @Test
    void successfulPublishMovesPendingToProcessed() throws Exception {
        OutboxEvent event = pending(OutboxEventType.EXPENSE_CREATED);
        when(repository.claimPendingBatch(10)).thenReturn(List.of(event));

        int claimed = processor.processBatch();

        assertThat(claimed).isEqualTo(1);
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PROCESSED);
        assertThat(event.getProcessedAt()).isEqualTo(NOW);
        assertThat(event.getRetryCount()).isZero();

        ArgumentCaptor<OutboxMessage> sent = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(publisher).publish(sent.capture());
        assertThat(sent.getValue().id()).isEqualTo(event.getId());
        assertThat(sent.getValue().eventType()).isEqualTo("EXPENSE_CREATED");
        assertThat(sent.getValue().aggregateType()).isEqualTo("EXPENSE");
        assertThat(sent.getValue().attempt()).isEqualTo(1);
    }

    @Test
    void failedPublishIncrementsRetryCountAndStaysPending() throws Exception {
        OutboxEvent event = pending(OutboxEventType.SETTLEMENT_RECORDED);
        when(repository.claimPendingBatch(10)).thenReturn(List.of(event));
        doThrow(new IllegalStateException("broker unavailable")).when(publisher).publish(any());

        processor.processBatch();

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getRetryCount()).isEqualTo(1);
        assertThat(event.getLastError()).isEqualTo("IllegalStateException: broker unavailable");
        assertThat(event.getProcessedAt()).isNull();
    }

    @Test
    void eventIsMarkedFailedAfterMaxRetries() throws Exception {
        OutboxEvent event = pending(OutboxEventType.EXPENSE_CREATED);
        when(repository.claimPendingBatch(10)).thenReturn(List.of(event));
        doThrow(new RuntimeException("still down")).when(publisher).publish(any());

        for (int i = 1; i < MAX_RETRIES; i++) {
            processor.processBatch();
            assertThat(event.getStatus()).as("after attempt %d", i).isEqualTo(OutboxStatus.PENDING);
        }
        processor.processBatch();

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(event.getRetryCount()).isEqualTo(MAX_RETRIES);
        verify(publisher, times(MAX_RETRIES)).publish(any());
    }

    @Test
    void retryThatSucceedsIsProcessedAndClearsTheError() throws Exception {
        OutboxEvent event = pending(OutboxEventType.EXPENSE_CREATED);
        when(repository.claimPendingBatch(10)).thenReturn(List.of(event));
        doThrow(new RuntimeException("blip")).doNothing().when(publisher).publish(any());

        processor.processBatch();
        processor.processBatch();

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PROCESSED);
        assertThat(event.getRetryCount()).isEqualTo(1);
        assertThat(event.getLastError()).isNull();

        ArgumentCaptor<OutboxMessage> sent = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(publisher, times(2)).publish(sent.capture());
        assertThat(sent.getAllValues()).extracting(OutboxMessage::attempt).containsExactly(1, 2);
    }

    @Test
    void oneFailingEventDoesNotBlockTheRestOfTheBatch() throws Exception {
        OutboxEvent bad = pending(OutboxEventType.EXPENSE_CREATED);
        OutboxEvent good = pending(OutboxEventType.SETTLEMENT_RECORDED);
        when(repository.claimPendingBatch(10)).thenReturn(List.of(bad, good));
        doThrow(new RuntimeException("bad payload")).when(publisher)
                .publish(org.mockito.ArgumentMatchers.argThat(m -> m != null && m.id().equals(bad.getId())));

        processor.processBatch();

        assertThat(bad.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(bad.getRetryCount()).isEqualTo(1);
        assertThat(good.getStatus()).isEqualTo(OutboxStatus.PROCESSED);
    }

    @Test
    void emptyOutboxDoesNothing() throws Exception {
        when(repository.claimPendingBatch(10)).thenReturn(List.of());

        assertThat(processor.processBatch()).isZero();
        verify(publisher, times(0)).publish(any());
    }

    @Test
    void veryLongErrorsAreTruncatedToFitTheColumn() throws Exception {
        OutboxEvent event = pending(OutboxEventType.EXPENSE_CREATED);
        when(repository.claimPendingBatch(10)).thenReturn(List.of(event));
        doThrow(new RuntimeException("x".repeat(5000))).when(publisher).publish(any());

        processor.processBatch();

        assertThat(event.getLastError()).hasSize(OutboxEvent.MAX_ERROR_LENGTH);
    }
}
