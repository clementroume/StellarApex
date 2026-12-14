-- Lot G, PR 1 (D291-D293): cancellation deadline, waitlist, missed classes.

-- Bookings: waitlist entries live in the same row (one per member and class).
ALTER TABLE bookings DROP CONSTRAINT bookings_status_check;
ALTER TABLE bookings
    ADD CONSTRAINT bookings_status_check CHECK (status IN ('BOOKED', 'WAITLISTED', 'CANCELLED', 'EXPIRED'));
ALTER TABLE bookings DROP CONSTRAINT bookings_cancel_reason_check;
ALTER TABLE bookings
    ADD CONSTRAINT bookings_cancel_reason_check CHECK (cancel_reason IN
        ('ATHLETE', 'STAFF', 'SLOT_CANCELLED', 'MEMBERSHIP_ENDED', 'PROMOTED_ELSEWHERE'));
ALTER TABLE bookings DROP CONSTRAINT bookings_source_check;
ALTER TABLE bookings
    ADD CONSTRAINT bookings_source_check CHECK (source IN ('ATHLETE', 'STAFF', 'WALK_IN', 'WAITLIST'));

-- Order of the waitlist (D292), set when the member joins it
ALTER TABLE bookings ADD COLUMN waitlisted_at TIMESTAMPTZ;
-- Instant the member got a place from the waitlist
ALTER TABLE bookings ADD COLUMN promoted_at TIMESTAMPTZ;
-- Cancelled by the member after the box's cancellation deadline: a missed class (D291, D293)
ALTER TABLE bookings ADD COLUMN late_cancel BOOLEAN NOT NULL DEFAULT FALSE;
-- A missed class (absent or late cancellation) excused by staff: never counted (D293)
ALTER TABLE bookings ADD COLUMN excused BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_bookings_waitlist ON bookings (slot_id, waitlisted_at, id) WHERE status = 'WAITLISTED';
CREATE INDEX idx_bookings_user_status ON bookings (user_id, status);

-- Settings of the box (defaults keep the lot F behaviour)
ALTER TABLE gym_planning_settings
    ADD COLUMN cancellation_deadline_minutes INTEGER NOT NULL DEFAULT 0
        CHECK (cancellation_deadline_minutes BETWEEN 0 AND 1440);
ALTER TABLE gym_planning_settings
    ADD COLUMN promotion_margin_minutes INTEGER NOT NULL DEFAULT 30
        CHECK (promotion_margin_minutes BETWEEN 0 AND 240);
-- null = no blocking (D293)
ALTER TABLE gym_planning_settings
    ADD COLUMN no_show_limit INTEGER CHECK (no_show_limit BETWEEN 1 AND 10);
ALTER TABLE gym_planning_settings
    ADD COLUMN no_show_period_days INTEGER NOT NULL DEFAULT 30
        CHECK (no_show_period_days BETWEEN 7 AND 90);
