-- V1: core SplitLedger tables.
-- Conventions: UUID primary keys, TIMESTAMPTZ timestamps, NUMERIC(19, 4) money,
-- ISO-4217 currency codes stored as 3 upper-case letters.

CREATE TABLE users (
    id           UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    email        VARCHAR(320) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Emails are unique regardless of case.
CREATE UNIQUE INDEX ux_users_email_lower ON users (lower(email));

CREATE TABLE expense_groups (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(500),
    currency    VARCHAR(3)   NOT NULL,
    created_by  UUID         NOT NULL REFERENCES users (id),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version     BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_expense_groups_currency CHECK (currency ~ '^[A-Z]{3}$')
);

CREATE INDEX ix_expense_groups_created_by ON expense_groups (created_by);

CREATE TABLE group_members (
    id        UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id  UUID        NOT NULL REFERENCES expense_groups (id) ON DELETE CASCADE,
    user_id   UUID        NOT NULL REFERENCES users (id),
    role      VARCHAR(20) NOT NULL,
    joined_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_group_members_group_user UNIQUE (group_id, user_id),
    CONSTRAINT ck_group_members_role CHECK (role IN ('OWNER', 'MEMBER'))
);

CREATE INDEX ix_group_members_user ON group_members (user_id);

CREATE TABLE expenses (
    id           UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id     UUID          NOT NULL REFERENCES expense_groups (id) ON DELETE CASCADE,
    paid_by      UUID          NOT NULL REFERENCES users (id),
    created_by   UUID          NOT NULL REFERENCES users (id),
    description  VARCHAR(255)  NOT NULL,
    amount       NUMERIC(19, 4) NOT NULL,
    currency     VARCHAR(3)    NOT NULL,
    expense_date DATE          NOT NULL,
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version      BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT ck_expenses_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_expenses_currency CHECK (currency ~ '^[A-Z]{3}$')
);

CREATE INDEX ix_expenses_group_date ON expenses (group_id, expense_date DESC);
CREATE INDEX ix_expenses_paid_by ON expenses (paid_by);
CREATE INDEX ix_expenses_created_by ON expenses (created_by);

CREATE TABLE expense_splits (
    id         UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    expense_id UUID           NOT NULL REFERENCES expenses (id) ON DELETE CASCADE,
    user_id    UUID           NOT NULL REFERENCES users (id),
    amount     NUMERIC(19, 4) NOT NULL,
    created_at TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT ux_expense_splits_expense_user UNIQUE (expense_id, user_id),
    CONSTRAINT ck_expense_splits_amount_non_negative CHECK (amount >= 0)
);

CREATE INDEX ix_expense_splits_user ON expense_splits (user_id);
