-- ==================================================================================
-- RIGEL (planning, lot F, D260-D282): tracks, recurring week, dated classes, bookings.
-- Gyms, users and sessions belong to Antares and Aldebaran: referenced by id, never by foreign key.
-- ==================================================================================

-- A line of classes of a box: "WOD", "WOD 2", "Haltéro", "Kids" (D263)
CREATE TABLE tracks
(
    id           BIGSERIAL PRIMARY KEY,
    gym_id       BIGINT      NOT NULL,
    name         VARCHAR(40) NOT NULL,
    -- Aldebaran session type and discipline, copied (a contract test compares the lists)
    session_type VARCHAR(20) NOT NULL CHECK (session_type IN ('WOD', 'SPECIALTY')),
    discipline   VARCHAR(20) NOT NULL,
    color        VARCHAR(20) NOT NULL,
    sort_order   INTEGER     NOT NULL DEFAULT 0,
    archived_at  TIMESTAMPTZ,
    version      BIGINT      NOT NULL DEFAULT 0
);
CREATE INDEX idx_tracks_gym ON tracks (gym_id);

-- The recurring week, in the box's local time (D265: changed "from a date" by splitting the row)
CREATE TABLE recurring_slots
(
    id               BIGSERIAL PRIMARY KEY,
    gym_id           BIGINT   NOT NULL,
    track_id         BIGINT   NOT NULL REFERENCES tracks (id),
    day_of_week      SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    start_time       TIME     NOT NULL,
    duration_minutes INTEGER  NOT NULL CHECK (duration_minutes BETWEEN 15 AND 240),
    capacity         INTEGER  NOT NULL CHECK (capacity BETWEEN 1 AND 200),
    coach_id         BIGINT,
    valid_from       DATE     NOT NULL,
    valid_until      DATE,
    version          BIGINT   NOT NULL DEFAULT 0,
    CONSTRAINT chk_recurring_slots_validity CHECK (valid_until IS NULL OR valid_until >= valid_from)
);
CREATE INDEX idx_recurring_slots_gym ON recurring_slots (gym_id);

-- Dated classes: occurrences of the recurring week written over a sliding horizon (D262), or one-offs
CREATE TABLE slots
(
    id                BIGSERIAL PRIMARY KEY,
    gym_id            BIGINT      NOT NULL,
    track_id          BIGINT      NOT NULL REFERENCES tracks (id),
    recurring_slot_id BIGINT REFERENCES recurring_slots (id),
    local_date        DATE        NOT NULL,
    -- Local start time in the box's zone (kept to move classes when the zone changes)
    start_time        TIME        NOT NULL,
    starts_at         TIMESTAMPTZ NOT NULL,
    ends_at           TIMESTAMPTZ NOT NULL,
    capacity          INTEGER     NOT NULL CHECK (capacity BETWEEN 1 AND 200),
    coach_id          BIGINT,
    status            VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED', 'CANCELLED')),
    cancel_note       VARCHAR(200),
    -- Aldebaran session the class belongs to (D276): AUTO, MANUAL (staff choice, null = none), NONE
    session_id        BIGINT,
    session_link      VARCHAR(10) NOT NULL DEFAULT 'NONE' CHECK (session_link IN ('AUTO', 'MANUAL', 'NONE')),
    -- Instant Rigel opened the class (presumed presences, journals pushed, D266)
    started_at        TIMESTAMPTZ,
    version           BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT uk_slots_recurring_date UNIQUE (recurring_slot_id, local_date),
    CONSTRAINT chk_slots_times CHECK (ends_at > starts_at)
);
CREATE INDEX idx_slots_gym_starts ON slots (gym_id, starts_at);
CREATE INDEX idx_slots_session ON slots (session_id) WHERE session_id IS NOT NULL;
CREATE INDEX idx_slots_to_open ON slots (starts_at) WHERE started_at IS NULL AND status = 'SCHEDULED';

-- One row per member and class, reactivated when they book again (D265)
CREATE TABLE bookings
(
    id            BIGSERIAL PRIMARY KEY,
    slot_id       BIGINT      NOT NULL REFERENCES slots (id) ON DELETE CASCADE,
    user_id       BIGINT      NOT NULL,
    status        VARCHAR(20) NOT NULL CHECK (status IN ('BOOKED', 'CANCELLED')),
    cancel_reason VARCHAR(20) CHECK (cancel_reason IN ('ATHLETE', 'STAFF', 'SLOT_CANCELLED', 'MEMBERSHIP_ENDED')),
    source        VARCHAR(10) NOT NULL CHECK (source IN ('ATHLETE', 'STAFF', 'WALK_IN')),
    -- null = presumed present once the class started (D266)
    attendance    VARCHAR(10) CHECK (attendance IN ('PRESENT', 'ABSENT')),
    created_by    BIGINT      NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    updated_by    BIGINT      NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL,
    version       BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT uk_bookings_slot_user UNIQUE (slot_id, user_id)
);
CREATE INDEX idx_bookings_user ON bookings (user_id);

-- Planning settings of a box (default: 14 days of booking window)
CREATE TABLE gym_planning_settings
(
    gym_id              BIGINT PRIMARY KEY,
    booking_window_days INTEGER NOT NULL CHECK (booking_window_days BETWEEN 1 AND 60)
);

-- Projection of the boxes' Aldebaran sessions (events), to link classes to them (D276)
CREATE TABLE session_refs
(
    session_id   BIGINT PRIMARY KEY,
    gym_id       BIGINT      NOT NULL,
    session_type VARCHAR(20) NOT NULL,
    discipline   VARCHAR(20) NOT NULL,
    date         DATE        NOT NULL,
    end_date     DATE        NOT NULL,
    title        VARCHAR(100)
);
CREATE INDEX idx_session_refs_gym_dates ON session_refs (gym_id, date, end_date);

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
