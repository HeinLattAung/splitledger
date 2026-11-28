-- V5: activity feed and invite links.

-- 1. Activity feed. Every outbox event now also records which group it belongs to and who
--    caused it, so a group's feed is a single indexed query over outbox_events.
ALTER TABLE outbox_events
    ADD COLUMN group_id UUID,
    ADD COLUMN actor_id UUID;

-- Events written before V5 carry both values in their JSON payload (the API response).
UPDATE outbox_events
SET group_id = (payload ->> 'groupId')::uuid,
    actor_id = (payload ->> 'createdBy')::uuid
WHERE event_type IN ('EXPENSE_CREATED', 'SETTLEMENT_RECORDED')
  AND group_id IS NULL;

-- Newest first, with id as a tie-breaker for keyset paging ("before" cursor).
CREATE INDEX ix_outbox_events_group_activity
    ON outbox_events (group_id, created_at DESC, id DESC)
    WHERE group_id IS NOT NULL;

-- 2. Invite links. Only a SHA-256 hash of each code is stored, so a database leak does not
--    reveal working links. A link works for any number of people until it expires or is revoked.
CREATE TABLE group_invites (
    id         UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id   UUID        NOT NULL REFERENCES expense_groups (id) ON DELETE CASCADE,
    code_hash  VARCHAR(64) NOT NULL,
    created_by UUID        NOT NULL REFERENCES users (id),
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ux_group_invites_code_hash UNIQUE (code_hash),
    CONSTRAINT ck_group_invites_expiry CHECK (expires_at > created_at)
);

CREATE INDEX ix_group_invites_group ON group_invites (group_id);
CREATE INDEX ix_group_invites_created_by ON group_invites (created_by);
