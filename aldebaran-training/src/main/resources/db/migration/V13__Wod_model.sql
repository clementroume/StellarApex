-- Lot E, PR B: the WOD model (D198, docs-private/catalogue/decisions-synthese-modele.md and
-- maquettes/decisions-maquettes.md). Every rule the timer, the whiteboard, the score entry or the
-- weekly balance reads becomes a real field; rare rules go to a FR / EN "standard" text.

-- ----------------------------------------------------------------------------------
-- Carried load: the vest fields become a carried load (vest or backpack), optional or not, on all
-- the lines (default) or on some of them.
ALTER TABLE wods RENAME COLUMN vest_weight TO carried_load;
ALTER TABLE wods RENAME COLUMN vest_weight_female TO carried_load_female;
ALTER TABLE wods RENAME COLUMN vest_weight_unit TO carried_load_unit;
ALTER TABLE wods DROP CONSTRAINT chk_wods_vest_unit;
ALTER TABLE wods
    ADD CONSTRAINT chk_wods_carried_load_unit CHECK (carried_load_unit IS NULL
        OR carried_load_unit IN ('KG', 'LBS')),
    ADD COLUMN carried_load_type      VARCHAR(10)
        CONSTRAINT chk_wods_carried_load_type CHECK (carried_load_type IS NULL
            OR carried_load_type IN ('VEST', 'BACKPACK')),
    ADD COLUMN carried_load_optional  BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN carried_load_all_lines BOOLEAN NOT NULL DEFAULT TRUE;
UPDATE wods SET carried_load_type = 'VEST' WHERE carried_load IS NOT NULL OR carried_load_female IS NOT NULL;

-- ----------------------------------------------------------------------------------
-- Format and time of the WOD
ALTER TABLE wods
    -- Blocks (wod_blocks) repeated until the time cap (17.2)
    ADD COLUMN blocks_repeat                BOOLEAN NOT NULL DEFAULT FALSE,
    -- Time gained (16.2: a block finished in time adds 4 min; 13.5: every 3 rounds)
    ADD COLUMN time_gain_seconds            INTEGER CHECK (time_gain_seconds IS NULL OR time_gain_seconds > 0),
    ADD COLUMN time_gain_every_rounds       INTEGER CHECK (time_gain_every_rounds IS NULL OR time_gain_every_rounds > 0),
    -- Linked WOD (18.2a follows 18.2): start offset and shared time cap
    ADD COLUMN follows_wod_id               BIGINT REFERENCES wods (id) ON DELETE SET NULL,
    ADD COLUMN follows_start_offset_seconds INTEGER CHECK (follows_start_offset_seconds IS NULL
        OR follows_start_offset_seconds >= 0),
    ADD COLUMN follows_shared_cap           BOOLEAN NOT NULL DEFAULT FALSE,
    -- Score: normal, or the sum of the round times; a time where higher is better (hold)
    ADD COLUMN score_mode                   VARCHAR(30) NOT NULL DEFAULT 'NORMAL'
        CONSTRAINT chk_wods_score_mode CHECK (score_mode IN ('NORMAL', 'SUM_OF_ROUND_TIMES')),
    ADD COLUMN higher_is_better             BOOLEAN NOT NULL DEFAULT FALSE,
    -- Women's values when they differ
    ADD COLUMN reps_per_round_female        INTEGER CHECK (reps_per_round_female IS NULL OR reps_per_round_female >= 1),
    ADD COLUMN time_cap_seconds_female      INTEGER CHECK (time_cap_seconds_female IS NULL OR time_cap_seconds_female >= 0),
    -- Rest as needed (N RM tests), bar every N seconds (bar ladders), attempts per lift (Total: 3)
    ADD COLUMN rest_as_needed               BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN bar_interval_seconds         INTEGER CHECK (bar_interval_seconds IS NULL OR bar_interval_seconds > 0),
    ADD COLUMN attempts_per_lift            INTEGER CHECK (attempts_per_lift IS NULL OR attempts_per_lift > 0),
    -- Lines done in any order and split as the athlete likes (Murph), buy-in and buy-out kept
    ADD COLUMN partitioned                  BOOLEAN NOT NULL DEFAULT FALSE,
    -- Rare rules nothing reads (FR / EN)
    ADD COLUMN standard_en                  TEXT,
    ADD COLUMN standard_fr                  TEXT,
    -- Official Scaled format: only the values that change (15.2, 15.4)
    ADD COLUMN scaled_structure             VARCHAR(20),
    ADD COLUMN scaled_rounds                INTEGER CHECK (scaled_rounds IS NULL OR scaled_rounds >= 1),
    ADD COLUMN scaled_reps_per_round        INTEGER CHECK (scaled_reps_per_round IS NULL OR scaled_reps_per_round >= 1),
    ADD COLUMN scaled_time_cap_seconds      INTEGER CHECK (scaled_time_cap_seconds IS NULL OR scaled_time_cap_seconds >= 0),
    ADD COLUMN scaled_rep_scheme            VARCHAR(100),
    -- Team: imposed composition (null = free), team score, relay handover
    ADD COLUMN team_men                     INTEGER CHECK (team_men IS NULL OR team_men >= 0),
    ADD COLUMN team_women                   INTEGER CHECK (team_women IS NULL OR team_women >= 0),
    ADD COLUMN team_score_mode              VARCHAR(30)
        CONSTRAINT chk_wods_team_score_mode CHECK (team_score_mode IS NULL OR team_score_mode IN
            ('SUM_OF_MEMBER_BESTS', 'TOTAL_LOAD_LIFTED', 'SUM_OF_GROUP_TIMES')),
    ADD COLUMN relay_handover               VARCHAR(20)
        CONSTRAINT chk_wods_relay_handover CHECK (relay_handover IS NULL OR relay_handover IN
            ('WHOLE_WOD', 'EVERY_SET', 'EVERY_ROUND'));

-- Team modes: two teams side by side (PARALLEL), staggered starts (STAGGERED)
ALTER TABLE wods DROP CONSTRAINT wods_team_mode_check;
ALTER TABLE wods ADD CONSTRAINT chk_wods_team_mode CHECK (team_mode IS NULL OR team_mode IN
    ('YOU_GO_I_GO', 'SPLIT', 'SYNCHRO', 'PARALLEL', 'STAGGERED'));

CREATE INDEX idx_wods_follows_wod_id ON wods (follows_wod_id);

-- ----------------------------------------------------------------------------------
-- Blocks: contiguous lines (wod_movements.block_index), with their own rounds, cap and rest after
CREATE TABLE wod_blocks
(
    id                 BIGSERIAL PRIMARY KEY,
    wod_id             BIGINT  NOT NULL REFERENCES wods (id) ON DELETE CASCADE,
    block_index        INTEGER NOT NULL CHECK (block_index >= 1),
    rounds             INTEGER CHECK (rounds IS NULL OR rounds >= 1),
    time_cap_seconds   INTEGER CHECK (time_cap_seconds IS NULL OR time_cap_seconds >= 0),
    rest_after_seconds INTEGER CHECK (rest_after_seconds IS NULL OR rest_after_seconds >= 0),
    CONSTRAINT uk_wod_blocks_index UNIQUE (wod_id, block_index)
);

-- Relay groups of a team WOD: order, size and imposed sexes
CREATE TABLE wod_team_groups
(
    id          BIGSERIAL PRIMARY KEY,
    wod_id      BIGINT  NOT NULL REFERENCES wods (id) ON DELETE CASCADE,
    group_index INTEGER NOT NULL CHECK (group_index >= 1),
    size        INTEGER NOT NULL CHECK (size >= 1),
    men         INTEGER CHECK (men IS NULL OR men >= 0),
    women       INTEGER CHECK (women IS NULL OR women >= 0),
    CONSTRAINT uk_wod_team_groups_index UNIQUE (wod_id, group_index)
);

-- ----------------------------------------------------------------------------------
-- Lines
ALTER TABLE wod_movements DROP CONSTRAINT wod_movements_team_split_check;
ALTER TABLE wod_movements
    ALTER COLUMN team_split TYPE VARCHAR(20),
    ADD COLUMN block_index                 INTEGER CHECK (block_index IS NULL OR block_index >= 1),
    ADD COLUMN group_index                 INTEGER CHECK (group_index IS NULL OR group_index >= 1),
    -- One rep = this distance (17.2 lunges: 5 ft); the score entry turns a distance into reps
    ADD COLUMN rep_distance                DOUBLE PRECISION CHECK (rep_distance IS NULL OR rep_distance > 0),
    ADD COLUMN rep_distance_unit           VARCHAR(20)
        CONSTRAINT chk_wm_rep_distance_unit CHECK (rep_distance_unit IS NULL OR rep_distance_unit IN
            ('METERS', 'CENTIMETERS', 'INCHES', 'FEET', 'YARDS')),
    -- Women's reps when they differ ("0" = line absent for women)
    ADD COLUMN reps_scheme_female          VARCHAR(50),
    -- Distance per round (in distance_unit), reps added every N rounds
    ADD COLUMN distance_scheme             VARCHAR(100),
    ADD COLUMN reps_increment              INTEGER CHECK (reps_increment IS NULL OR reps_increment > 0),
    ADD COLUMN reps_increment_every_rounds INTEGER CHECK (reps_increment_every_rounds IS NULL
        OR reps_increment_every_rounds > 0),
    -- Load as a multiple of the body weight (men / women)
    ADD COLUMN bodyweight_ratio            DOUBLE PRECISION CHECK (bodyweight_ratio IS NULL OR bodyweight_ratio > 0),
    ADD COLUMN bodyweight_ratio_female     DOUBLE PRECISION CHECK (bodyweight_ratio_female IS NULL
        OR bodyweight_ratio_female > 0),
    ADD COLUMN unbroken                    BOOLEAN NOT NULL DEFAULT FALSE,
    -- Max reps in the time left
    ADD COLUMN max_reps                    BOOLEAN NOT NULL DEFAULT FALSE,
    -- The line must be finished before this time (men / women), else the WOD stops there
    ADD COLUMN cutoff_seconds              INTEGER CHECK (cutoff_seconds IS NULL OR cutoff_seconds > 0),
    ADD COLUMN cutoff_seconds_female       INTEGER CHECK (cutoff_seconds_female IS NULL OR cutoff_seconds_female > 0),
    -- Partner WOD: order of the Hold line kept while this line is done
    ADD COLUMN partner_hold_line           INTEGER CHECK (partner_hold_line IS NULL OR partner_hold_line >= 1),
    -- Official Scaled version: line removed in Scaled, or line of the Scaled version only
    ADD COLUMN scaled_removed              BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN scaled_only                 BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN scaled_standard_en          TEXT,
    ADD COLUMN scaled_standard_fr          TEXT,
    ADD COLUMN standard_en                 TEXT,
    ADD COLUMN standard_fr                 TEXT,
    -- Team: athletes working at the same time, who does it in a mixed pair
    ADD COLUMN workers_at_once             INTEGER CHECK (workers_at_once IS NULL OR workers_at_once >= 1),
    ADD COLUMN performed_by                VARCHAR(10)
        CONSTRAINT chk_wm_performed_by CHECK (performed_by IS NULL OR performed_by IN ('MEN', 'WOMEN')),
    -- Carried load on this line when the WOD's load is not on all the lines
    ADD COLUMN carries_load                BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT chk_wm_scaled_flags CHECK (NOT (scaled_removed AND scaled_only)),
    ADD CONSTRAINT chk_wm_team_split CHECK (team_split IN ('TOTAL', 'EACH', 'EACH_IN_TURN', 'TOGETHER'));

-- Values of a line by place in the relay (load ladders in relay)
CREATE TABLE wod_movement_position_values
(
    id              BIGSERIAL PRIMARY KEY,
    wod_movement_id BIGINT           NOT NULL REFERENCES wod_movements (id) ON DELETE CASCADE,
    position        INTEGER          NOT NULL CHECK (position >= 1),
    field           VARCHAR(20)      NOT NULL
        CONSTRAINT chk_wmpv_field CHECK (field IN ('REPS', 'WEIGHT', 'WEIGHT_FEMALE', 'DISTANCE', 'CALORIES')),
    value           DOUBLE PRECISION NOT NULL CHECK (value >= 0),
    CONSTRAINT uk_wmpv UNIQUE (wod_movement_id, position, field)
);

-- ----------------------------------------------------------------------------------
-- Scores: the time of each round when the WOD scores the sum of the round times
CREATE TABLE score_round_times
(
    id          BIGSERIAL PRIMARY KEY,
    score_id    BIGINT  NOT NULL REFERENCES scores (id) ON DELETE CASCADE,
    round_index INTEGER NOT NULL CHECK (round_index >= 1),
    seconds     INTEGER NOT NULL CHECK (seconds >= 0),
    CONSTRAINT uk_score_round_times UNIQUE (score_id, round_index)
);

-- Block reached of a WOD with tiers (16.2), and a carried load left aside (score then Scaled)
ALTER TABLE scores
    ADD COLUMN block_reached       INTEGER CHECK (block_reached IS NULL OR block_reached >= 1),
    ADD COLUMN without_carried_load BOOLEAN NOT NULL DEFAULT FALSE,
    -- Computed team score (sum of the members' bests, total load lifted): the member's own value, in kg
    ADD COLUMN member_value_kg      DOUBLE PRECISION CHECK (member_value_kg IS NULL OR member_value_kg >= 0);

-- "5 x 5" of For Quality (D198): the structure alone counts, never the WOD's free text. A WOD written
-- "N x M" gives its lines N sets (and M reps when the line has none).
UPDATE wod_movements wm
SET sets        = CAST(substring(w.rep_scheme FROM '^\s*(\d+)\s*[xX×]\s*\d+\s*$') AS INTEGER),
    reps_scheme = COALESCE(wm.reps_scheme, substring(w.rep_scheme FROM '^\s*\d+\s*[xX×]\s*(\d+)\s*$'))
FROM wods w
WHERE w.id = wm.wod_id
  AND w.wod_type = 'FOR_QUALITY'
  AND wm.sets IS NULL
  AND (wm.reps_scheme IS NULL OR wm.reps_scheme ~ '^\s*\d+\s*$')
  AND w.rep_scheme ~ '^\s*\d+\s*[xX×]\s*\d+\s*$';
