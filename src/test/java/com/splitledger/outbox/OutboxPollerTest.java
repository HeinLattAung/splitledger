package com.splitledger.outbox;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

class OutboxPollerTest {

    private final OutboxProcessor processor = mock(OutboxProcessor.class);
    private final OutboxPoller poller = new OutboxPoller(processor, new OutboxProperties(50, 5, 4));

    @Test
    void stopsAfterAShortBatch() {
        when(processor.processBatch()).thenReturn(50, 50, 7);

        poller.poll();

        verify(processor, times(3)).processBatch();
    }

    @Test
    void emptyOutboxTakesOneQuery() {
        when(processor.processBatch()).thenReturn(0);

        poller.poll();

        verify(processor, times(1)).processBatch();
    }

    @Test
    void neverDrainsMoreThanMaxBatchesPerPoll() {
        when(processor.processBatch()).thenReturn(50);

        poller.poll();

        verify(processor, times(4)).processBatch();
    }

    @Test
    void databaseErrorIsSwallowedSoTheScheduleKeepsRunning() {
        when(processor.processBatch()).thenThrow(new DataAccessResourceFailureException("db down"));

        poller.poll(); // must not throw

        verify(processor, times(1)).processBatch();
    }
}
