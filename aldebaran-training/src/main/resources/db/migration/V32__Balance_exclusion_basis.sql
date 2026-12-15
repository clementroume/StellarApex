-- An exclusion of the balance control (D316) holds for the line as it was validated: its reason and
-- its text. A line rewritten in place (same id) or judged otherwise after a catalog change goes back
-- to the lines to check. Exclusions validated before this column have no basis: checked again.

ALTER TABLE balance_line_exclusions
    ADD COLUMN reason      VARCHAR(20),
    ADD COLUMN reps_scheme VARCHAR(50);
