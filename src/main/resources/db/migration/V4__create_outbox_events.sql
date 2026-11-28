-- V4: transactional outbox. Rows are written in the same transaction as the business change
-- and later dispatched by OutboxPoller.

CREATE TABLE outbox_events (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type VARCHAR(50)  NOT NULL,
    aggregate_id   UUID         NOT NULL,
    event_type     VARCHAR(50)  NOT NULL,
    payload        JSONB        NOT NULL,
    status         VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    retry_count    INTEGER      NOT NULL DEFAULT 0,
    -- Not in the original column list: keeps the last dispatch error for diagnosing FAILED rows.
    last_error     VARCHAR(1000),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    processed_at   TIMESTAMPTZ,
    CONSTRAINT ck_outbox_events_status CHECK (status IN ('PENDING', 'PROCESSED', 'FAILED')),
    CONSTRAINT ck_outbox_events_retry_count CHECK (retry_count >= 0)
);

-- The poller only ever scans PENDING rows oldest-first; a partial index keeps that scan
-- small no matter how many PROCESSED rows accumulate.
CREATE INDEX ix_outbox_events_pending ON outbox_events (created_at, id) WHERE status = 'PENDING';
CREATE INDEX ix_outbox_events_aggregate ON outbox_events (aggregate_type, aggregate_id);
