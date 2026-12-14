-- Lot F (Rigel planning, D264-D272): the gym time zone moves to Antares, and Antares publishes events.

-- Time zone of the box (D267): read by Aldebaran and Rigel through the internal API. Aldebaran's
-- own copy (gym_session_settings.time_zone) is copied here and dropped by its migration.
ALTER TABLE gyms ADD COLUMN time_zone VARCHAR(64) NOT NULL DEFAULT 'Europe/Paris';

-- Owners and Programmers hold every permission: the new MANAGE_SCHEDULE is stored with the others.
INSERT INTO membership_permissions (membership_id, permission)
SELECT m.id, 'MANAGE_SCHEDULE'
FROM memberships m
WHERE m.gym_role IN ('OWNER', 'PROGRAMMER')
ON CONFLICT DO NOTHING;

-- Outbox (sol-commons events, D268): written in the business transaction, relayed to RabbitMQ.
CREATE TABLE outbox_events
(
    id           UUID PRIMARY KEY,
    type         VARCHAR(100) NOT NULL,
    version      INTEGER      NOT NULL,
    payload      JSONB        NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL,
    published_at TIMESTAMPTZ,
    attempts     INTEGER      NOT NULL DEFAULT 0
);
CREATE INDEX idx_outbox_events_unpublished ON outbox_events (created_at, id) WHERE published_at IS NULL;
CREATE INDEX idx_outbox_events_published ON outbox_events (published_at) WHERE published_at IS NOT NULL;

-- Events already handled (deduplication of "at least once" deliveries).
CREATE TABLE processed_events
(
    event_id     UUID PRIMARY KEY,
    type         VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_processed_events_processed_at ON processed_events (processed_at);
