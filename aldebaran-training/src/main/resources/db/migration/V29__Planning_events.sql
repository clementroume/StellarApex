-- Lot F (Rigel planning, D267-D271): events with Rigel, the time zone read from Antares.

-- End of the last scheduled class linked to the session (Rigel event rigel.session.slots-changed);
-- AFTER / AFTER_PARTICIPANTS content opens then (D271), the next day at 00:00 without classes.
ALTER TABLE sessions ADD COLUMN planned_until TIMESTAMPTZ;

-- The gym time zone now lives in Antares (D267). Copy the boxes' values there when both schemas
-- share the database (local stack), then drop Aldebaran's copy.
DO
$$
    BEGIN
        IF EXISTS (SELECT 1
                   FROM information_schema.columns
                   WHERE table_schema = 'antares'
                     AND table_name = 'gyms'
                     AND column_name = 'time_zone') THEN
            UPDATE antares.gyms g
            SET time_zone = s.time_zone
            FROM aldebaran.gym_session_settings s
            WHERE s.gym_id = g.id;
        END IF;
    END
$$;
ALTER TABLE gym_session_settings DROP COLUMN time_zone;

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
