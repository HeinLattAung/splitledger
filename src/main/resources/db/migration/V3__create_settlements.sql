-- V3: settlements, i.e. money paid directly from one member to another to clear debts.

CREATE TABLE settlements (
    id              UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id        UUID           NOT NULL REFERENCES expense_groups (id) ON DELETE CASCADE,
    payer_id        UUID           NOT NULL REFERENCES users (id),
    payee_id        UUID           NOT NULL REFERENCES users (id),
    amount          NUMERIC(19, 4) NOT NULL,
    currency        VARCHAR(3)     NOT NULL,
    settlement_date DATE           NOT NULL,
    note            VARCHAR(255),
    created_by      UUID           NOT NULL REFERENCES users (id),
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT ck_settlements_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_settlements_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_settlements_distinct_parties CHECK (payer_id <> payee_id)
);

CREATE INDEX ix_settlements_group_date ON settlements (group_id, settlement_date DESC, created_at DESC);
CREATE INDEX ix_settlements_payer ON settlements (payer_id);
CREATE INDEX ix_settlements_payee ON settlements (payee_id);
CREATE INDEX ix_settlements_created_by ON settlements (created_by);
