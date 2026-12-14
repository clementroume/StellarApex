-- Lot G, PR 2 (D294, D295): the box's plans, their tracks and the plans given to members.

-- Without a plan, a member books freely unless the box requires one (default: free, as in lot F)
ALTER TABLE gym_planning_settings ADD COLUMN plans_required BOOLEAN NOT NULL DEFAULT FALSE;

-- A plan of a box: unlimited, N classes a week / a calendar month, or a pack of N classes
CREATE TABLE plans
(
    id           BIGSERIAL PRIMARY KEY,
    gym_id       BIGINT      NOT NULL,
    name         VARCHAR(40) NOT NULL,
    kind         VARCHAR(10) NOT NULL CHECK (kind IN ('UNLIMITED', 'WEEKLY', 'MONTHLY', 'PACK')),
    max_bookings INTEGER CHECK (max_bookings BETWEEN 1 AND 500),
    sort_order   INTEGER     NOT NULL DEFAULT 0,
    -- Set when archived: no longer given, the plans already given keep it
    archived_at  TIMESTAMPTZ,
    version      BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT chk_plans_max_bookings CHECK ((kind = 'UNLIMITED') = (max_bookings IS NULL))
);
CREATE INDEX idx_plans_gym ON plans (gym_id);

-- The tracks a plan opens; none = every track of the box
CREATE TABLE plan_tracks
(
    plan_id  BIGINT NOT NULL REFERENCES plans (id) ON DELETE CASCADE,
    track_id BIGINT NOT NULL REFERENCES tracks (id),
    PRIMARY KEY (plan_id, track_id)
);

-- A plan given to a member over local days (one at a time per member and box, checked by Rigel)
CREATE TABLE member_plans
(
    id          BIGSERIAL PRIMARY KEY,
    gym_id      BIGINT      NOT NULL,
    user_id     BIGINT      NOT NULL,
    plan_id     BIGINT      NOT NULL REFERENCES plans (id),
    valid_from  DATE        NOT NULL,
    -- Last day included; null = no end (a pack always has one)
    valid_until DATE,
    created_by  BIGINT      NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_by  BIGINT      NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    version     BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT chk_member_plans_days CHECK (valid_until IS NULL OR valid_until >= valid_from)
);
CREATE INDEX idx_member_plans_member ON member_plans (gym_id, user_id, valid_from);
CREATE INDEX idx_member_plans_plan ON member_plans (plan_id);
