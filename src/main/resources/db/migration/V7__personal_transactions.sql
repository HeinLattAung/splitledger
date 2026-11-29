-- V7: personal money manager. Each user's own income and expenses, separate from group splitting.

CREATE TABLE personal_transactions (
    id          UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID           NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type        VARCHAR(7)     NOT NULL,
    amount      NUMERIC(19, 4) NOT NULL,
    currency    VARCHAR(3)     NOT NULL,
    category    VARCHAR(24)    NOT NULL,
    note        VARCHAR(255),
    occurred_at TIMESTAMPTZ    NOT NULL,
    created_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version     BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT ck_personal_transactions_type CHECK (type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT ck_personal_transactions_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_personal_transactions_currency CHECK (currency ~ '^[A-Z]{3}$')
);

-- History is read newest first per user, and summaries filter by user and time.
CREATE INDEX ix_personal_transactions_user_time ON personal_transactions (user_id, occurred_at DESC, id DESC);
