-- Admin control of the weekly balance (D316): a WOD line that counts nothing on purpose is marked
-- as a validated exclusion, with a note, so the control lists only what is left to look at. A
-- catalog line keeps its id (the R__ files upsert by WOD code and line order); the catalog
-- generator exports the exclusions of the catalog WODs too, so they survive a rebuilt database.

CREATE TABLE balance_line_exclusions
(
    wod_movement_id BIGINT PRIMARY KEY REFERENCES wod_movements (id) ON DELETE CASCADE,
    note            VARCHAR(500) NOT NULL,
    created_by      BIGINT       NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
