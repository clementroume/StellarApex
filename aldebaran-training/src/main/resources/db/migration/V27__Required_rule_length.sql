-- SUPPORT_ON_RINGS_OR_PARALLETTES (D248) is longer than the 30 characters of the rule column
ALTER TABLE movement_required_rules ALTER COLUMN rule TYPE VARCHAR(50);
