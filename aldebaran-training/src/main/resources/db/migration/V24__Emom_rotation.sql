-- Lot E, audit 10.4: an EMOM in rotation does one line per interval in turn (minute 1 = line 1, minute 2 =
-- line 2...), instead of every line in each interval.
ALTER TABLE wods
    ADD COLUMN rotating BOOLEAN NOT NULL DEFAULT FALSE;
