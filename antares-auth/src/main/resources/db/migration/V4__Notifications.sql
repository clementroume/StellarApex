-- Lot G (D296, D297, D307): Antares becomes the notification centre of the platform. It writes one
-- in-app notification per recipient from the events of the other services, and mails it unless the
-- user turned the e-mails of that family off.

-- Planning e-mails (place obtained, class cancelled, place freed); the in-app copy is always kept.
ALTER TABLE users ADD COLUMN planning_emails BOOLEAN NOT NULL DEFAULT true;

-- The text is never stored: Sirius writes it in the language shown from the kind and the data, and
-- the box name is read when shown (gym_id). Purged after 90 days.
CREATE TABLE notifications
(
    id              BIGSERIAL PRIMARY KEY,
    user_id         BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind            VARCHAR(40)  NOT NULL
        CONSTRAINT chk_notifications_kind CHECK (kind IN ('BOOKING_PROMOTED', 'SLOT_CANCELLED', 'PLACE_FREED')),
    gym_id          BIGINT,
    data            JSONB        NOT NULL,
    link            VARCHAR(255),
    created_at      TIMESTAMPTZ  NOT NULL,
    read_at         TIMESTAMPTZ,
    source_event_id UUID         NOT NULL UNIQUE
);
CREATE INDEX idx_notifications_user_created ON notifications (user_id, created_at DESC, id DESC);
CREATE INDEX idx_notifications_user_unread ON notifications (user_id) WHERE read_at IS NULL;
CREATE INDEX idx_notifications_created ON notifications (created_at);
