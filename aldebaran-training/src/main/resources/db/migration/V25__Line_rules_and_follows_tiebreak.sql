-- Lot E bis (D242, M1, M2): rules the reviewed catalog needs.
-- distance_female: the women's distance when it differs, in the line's distance unit.
-- athletes_on_implement: athletes holding the line's implement together (Worm, shared bar), team WODs only.
ALTER TABLE wod_movements
    ADD COLUMN distance_female       DOUBLE PRECISION CHECK (distance_female IS NULL OR distance_female > 0),
    ADD COLUMN athletes_on_implement INTEGER CHECK (athletes_on_implement IS NULL OR athletes_on_implement BETWEEN 2 AND 6);

-- M2: a WOD that follows another may break its ties by the athlete's score on that WOD (18.2a by 18.2).
ALTER TABLE wods
    ADD COLUMN follows_tiebreak BOOLEAN NOT NULL DEFAULT FALSE;
