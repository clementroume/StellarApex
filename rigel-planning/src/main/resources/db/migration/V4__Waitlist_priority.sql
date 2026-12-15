-- Restes lot, D311 (amends D292): a place freed while the waitlist promotes stays the waitlist's
-- until a promotion pass has run, even when that pass fails (Antares unavailable). Set in the
-- transaction that frees the place, cleared by the next complete pass; members cannot book the
-- place for themselves meanwhile (409 WAITLIST_PRIORITY), staff can.
ALTER TABLE slots ADD COLUMN promotion_due_at TIMESTAMPTZ;

CREATE INDEX idx_slots_promotion_due ON slots (promotion_due_at) WHERE promotion_due_at IS NOT NULL;
