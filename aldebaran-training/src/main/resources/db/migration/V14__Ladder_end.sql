-- Lot E, phase 5 bis: the last rung of an ascending ladder (Feeks climbs to 16), null when the
-- ladder is open to the time cap.
ALTER TABLE wods
    ADD COLUMN ladder_end INTEGER CHECK (ladder_end >= 1);
