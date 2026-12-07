-- Lot E bis (audit W5, C2, C3, C6, C11, D241, D245): removals, merges and renames the reviewed catalog decided.
-- Catalog rows live in the repeatable migrations, which never delete: what leaves the catalog leaves here. Every
-- statement matches by stable code and does nothing on a blank database (the repeatable files then carry the
-- reviewed state).

-- ----------------------------------------------------------------------------------
-- 1. A duplicate Games event (W5): removed when nothing relies on it (no score, copy, link or session)
-- ----------------------------------------------------------------------------------
DELETE FROM wods w
WHERE w.code = 'games-2026-swim-standard'
  AND NOT EXISTS (SELECT 1 FROM scores s WHERE s.wod_id = w.id)
  AND NOT EXISTS (SELECT 1 FROM wods c WHERE c.source_wod_id = w.id OR c.follows_wod_id = w.id)
  AND NOT EXISTS (SELECT 1 FROM session_blocks b WHERE b.wod_id = w.id);

-- ----------------------------------------------------------------------------------
-- 2. Suitcase Deadlift = Deadlift + ONE_ARM (C2, D199 P). A line without implement held a kettlebell. The usual
--    name moves to the Deadlift and fixes ONE_ARM alone, so a one-arm barbell deadlift is named too.
-- ----------------------------------------------------------------------------------
INSERT INTO movement_techniques (movement_id, technique)
SELECT m.id, 'ONE_ARM' FROM movements m
WHERE m.code = 'deadlift'
  AND EXISTS (SELECT 1 FROM movements s WHERE s.code = 'suitcase-deadlift')
  AND NOT EXISTS (SELECT 1 FROM movement_techniques t WHERE t.movement_id = m.id AND t.technique = 'ONE_ARM');

-- WOD lines
INSERT INTO wod_movement_equipment (wod_movement_id, equipment)
SELECT wm.id, 'KETTLEBELL' FROM wod_movements wm JOIN movements s ON s.id = wm.movement_id
WHERE s.code = 'suitcase-deadlift'
  AND NOT EXISTS (SELECT 1 FROM wod_movement_equipment e WHERE e.wod_movement_id = wm.id);
INSERT INTO wod_movement_techniques (wod_movement_id, technique)
SELECT wm.id, 'ONE_ARM' FROM wod_movements wm JOIN movements s ON s.id = wm.movement_id
WHERE s.code = 'suitcase-deadlift'
  AND NOT EXISTS (SELECT 1 FROM wod_movement_techniques t
                  WHERE t.wod_movement_id = wm.id AND t.technique IN ('ONE_ARM', 'DOUBLE'));

-- Official Scaled lines
INSERT INTO wod_scaled_line_equipment (wod_scaled_line_id, equipment)
SELECT sl.id, 'KETTLEBELL' FROM wod_scaled_lines sl JOIN movements s ON s.id = sl.movement_id
WHERE s.code = 'suitcase-deadlift'
  AND NOT EXISTS (SELECT 1 FROM wod_scaled_line_equipment e WHERE e.wod_scaled_line_id = sl.id);
INSERT INTO wod_scaled_line_techniques (wod_scaled_line_id, technique)
SELECT sl.id, 'ONE_ARM' FROM wod_scaled_lines sl JOIN movements s ON s.id = sl.movement_id
WHERE s.code = 'suitcase-deadlift'
  AND NOT EXISTS (SELECT 1 FROM wod_scaled_line_techniques t
                  WHERE t.wod_scaled_line_id = sl.id AND t.technique IN ('ONE_ARM', 'DOUBLE'));

-- Score lines (the variant done)
INSERT INTO score_line_equipment (score_line_id, equipment)
SELECT l.id, 'KETTLEBELL' FROM score_lines l JOIN movements s ON s.id = l.movement_id
WHERE s.code = 'suitcase-deadlift'
  AND NOT EXISTS (SELECT 1 FROM score_line_equipment e WHERE e.score_line_id = l.id);
INSERT INTO score_line_techniques (score_line_id, technique)
SELECT l.id, 'ONE_ARM' FROM score_lines l JOIN movements s ON s.id = l.movement_id
WHERE s.code = 'suitcase-deadlift'
  AND NOT EXISTS (SELECT 1 FROM score_line_techniques t
                  WHERE t.score_line_id = l.id AND t.technique IN ('ONE_ARM', 'DOUBLE'));

UPDATE wod_movements SET movement_id = (SELECT id FROM movements WHERE code = 'deadlift')
WHERE movement_id = (SELECT id FROM movements WHERE code = 'suitcase-deadlift');
UPDATE wod_scaled_lines SET movement_id = (SELECT id FROM movements WHERE code = 'deadlift')
WHERE movement_id = (SELECT id FROM movements WHERE code = 'suitcase-deadlift');
UPDATE score_lines SET movement_id = (SELECT id FROM movements WHERE code = 'deadlift')
WHERE movement_id = (SELECT id FROM movements WHERE code = 'suitcase-deadlift');
UPDATE movement_usual_names SET movement_id = (SELECT id FROM movements WHERE code = 'deadlift'),
                                techniques = 'ONE_ARM', equipment = ''
WHERE movement_id = (SELECT id FROM movements WHERE code = 'suitcase-deadlift')
  AND name_en = 'Suitcase Deadlift';

-- Records and weekly lifts are rebuilt from the scores at their next write (they read the variant done)
DELETE FROM movements WHERE code = 'suitcase-deadlift';

-- ----------------------------------------------------------------------------------
-- 3. Running loses WEIGHTED (C6, D199 R): the carried load and the object's equipment replace it
-- ----------------------------------------------------------------------------------
DELETE FROM movement_techniques t USING movements m
WHERE t.movement_id = m.id AND m.code = 'running' AND t.technique = 'WEIGHTED';
DELETE FROM wod_movement_techniques t USING wod_movements wm, movements m
WHERE t.wod_movement_id = wm.id AND wm.movement_id = m.id AND m.code = 'running' AND t.technique = 'WEIGHTED';
DELETE FROM wod_scaled_line_techniques t USING wod_scaled_lines sl, movements m
WHERE t.wod_scaled_line_id = sl.id AND sl.movement_id = m.id AND m.code = 'running' AND t.technique = 'WEIGHTED';
DELETE FROM score_line_techniques t USING score_lines l, movements m
WHERE t.score_line_id = l.id AND l.movement_id = m.id AND m.code = 'running' AND t.technique = 'WEIGHTED';

-- ----------------------------------------------------------------------------------
-- 4. Heaving Snatch Balance (C3, D245): the Catalyst Athletics term, code included (no production base yet)
-- ----------------------------------------------------------------------------------
UPDATE movement_usual_names SET name_en = 'Heaving Snatch Balance'
WHERE name_en = 'Heavy Snatch Balance'
  AND movement_id = (SELECT id FROM movements WHERE code = 'heavy-snatch-balance');
UPDATE movements SET code = 'heaving-snatch-balance', name = 'Heaving Snatch Balance'
WHERE code = 'heavy-snatch-balance';

-- ----------------------------------------------------------------------------------
-- 5. Categories (C11, D241): Split Squat is a lunge, the Thruster a complex (squat + press)
-- ----------------------------------------------------------------------------------
UPDATE movements SET category = 'LUNGES' WHERE code = 'split-squat';
UPDATE movements SET category = 'COMPLEXES' WHERE code = 'thruster';
