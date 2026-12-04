-- Lot E, phase 5 quinquies (decisions of 2026-12-04, docs-private/catalogue): one way to write a box, the hip thrust
-- carried by a technique, the tall muscle lifts as variants of their tall lift, the shrugs leave the high-hang start.

-- A height may now be a deficit (HSPU, deadlift) or a platform (atlas stone), each only with its technique
ALTER TABLE aldebaran.movements DROP CONSTRAINT chk_movements_height_kind;
ALTER TABLE aldebaran.movements ADD CONSTRAINT chk_movements_height_kind
    CHECK (height_kind IN ('BOX', 'TARGET', 'DEFICIT', 'PLATFORM'));

-- 1. The box is equipment, never a technique (Box Squat, Box Pistol)
INSERT INTO aldebaran.movement_equipment (movement_id, equipment)
SELECT t.movement_id, 'BOX' FROM aldebaran.movement_techniques t
WHERE t.technique = 'BOX'
  AND NOT EXISTS (SELECT 1 FROM aldebaran.movement_equipment e WHERE e.movement_id = t.movement_id AND e.equipment = 'BOX');
DELETE FROM aldebaran.movement_techniques WHERE technique = 'BOX';

UPDATE aldebaran.movement_usual_names
SET techniques = trim(regexp_replace(techniques, '(^| )BOX( |$)', ' ', 'g')),
    equipment = trim(coalesce(equipment, '') || ' BOX')
WHERE techniques ~ '(^| )BOX( |$)';

INSERT INTO aldebaran.wod_movement_equipment (wod_movement_id, equipment)
SELECT t.wod_movement_id, 'BOX' FROM aldebaran.wod_movement_techniques t
WHERE t.technique = 'BOX'
  AND NOT EXISTS (SELECT 1 FROM aldebaran.wod_movement_equipment e
                  WHERE e.wod_movement_id = t.wod_movement_id AND e.equipment = 'BOX');
DELETE FROM aldebaran.wod_movement_techniques WHERE technique = 'BOX';

INSERT INTO aldebaran.wod_scaled_line_equipment (wod_scaled_line_id, equipment)
SELECT t.wod_scaled_line_id, 'BOX' FROM aldebaran.wod_scaled_line_techniques t
WHERE t.technique = 'BOX'
  AND NOT EXISTS (SELECT 1 FROM aldebaran.wod_scaled_line_equipment e
                  WHERE e.wod_scaled_line_id = t.wod_scaled_line_id AND e.equipment = 'BOX');
DELETE FROM aldebaran.wod_scaled_line_techniques WHERE technique = 'BOX';

INSERT INTO aldebaran.score_line_equipment (score_line_id, equipment)
SELECT t.score_line_id, 'BOX' FROM aldebaran.score_line_techniques t
WHERE t.technique = 'BOX'
  AND NOT EXISTS (SELECT 1 FROM aldebaran.score_line_equipment e
                  WHERE e.score_line_id = t.score_line_id AND e.equipment = 'BOX');
DELETE FROM aldebaran.score_line_techniques WHERE technique = 'BOX';

-- 2. A hip thrust is a glute bridge with the shoulders on a bench (the bench alone may hold the feet)
INSERT INTO aldebaran.movement_techniques (movement_id, technique)
SELECT m.id, 'SHOULDERS_ELEVATED' FROM aldebaran.movements m
WHERE m.code = 'glute-bridge'
  AND NOT EXISTS (SELECT 1 FROM aldebaran.movement_techniques t
                  WHERE t.movement_id = m.id AND t.technique = 'SHOULDERS_ELEVATED');
UPDATE aldebaran.movement_usual_names u SET techniques = 'SHOULDERS_ELEVATED'
FROM aldebaran.movements m
WHERE m.id = u.movement_id AND m.code = 'glute-bridge' AND u.name_en = 'Hip Thrust';

INSERT INTO aldebaran.wod_movement_techniques (wod_movement_id, technique)
SELECT l.id, 'SHOULDERS_ELEVATED' FROM aldebaran.wod_movements l JOIN aldebaran.movements m ON m.id = l.movement_id
WHERE m.code = 'glute-bridge'
  AND EXISTS (SELECT 1 FROM aldebaran.wod_movement_equipment e WHERE e.wod_movement_id = l.id AND e.equipment = 'BENCH')
  AND NOT EXISTS (SELECT 1 FROM aldebaran.wod_movement_techniques t
                  WHERE t.wod_movement_id = l.id AND t.technique IN ('FEET_ELEVATED', 'SHOULDERS_ELEVATED'));
INSERT INTO aldebaran.wod_scaled_line_techniques (wod_scaled_line_id, technique)
SELECT l.id, 'SHOULDERS_ELEVATED' FROM aldebaran.wod_scaled_lines l JOIN aldebaran.movements m ON m.id = l.movement_id
WHERE m.code = 'glute-bridge'
  AND EXISTS (SELECT 1 FROM aldebaran.wod_scaled_line_equipment e
              WHERE e.wod_scaled_line_id = l.id AND e.equipment = 'BENCH')
  AND NOT EXISTS (SELECT 1 FROM aldebaran.wod_scaled_line_techniques t
                  WHERE t.wod_scaled_line_id = l.id AND t.technique IN ('FEET_ELEVATED', 'SHOULDERS_ELEVATED'));
INSERT INTO aldebaran.score_line_techniques (score_line_id, technique)
SELECT l.id, 'SHOULDERS_ELEVATED' FROM aldebaran.score_lines l JOIN aldebaran.movements m ON m.id = l.movement_id
WHERE m.code = 'glute-bridge'
  AND EXISTS (SELECT 1 FROM aldebaran.score_line_equipment e WHERE e.score_line_id = l.id AND e.equipment = 'BENCH')
  AND NOT EXISTS (SELECT 1 FROM aldebaran.score_line_techniques t
                  WHERE t.score_line_id = l.id AND t.technique IN ('FEET_ELEVATED', 'SHOULDERS_ELEVATED'));

-- 3. Tall Muscle Clean / Snatch = Tall Clean / Snatch + MUSCLE: lines move, the movements leave
INSERT INTO aldebaran.movement_techniques (movement_id, technique)
SELECT m.id, 'MUSCLE' FROM aldebaran.movements m
WHERE m.code IN ('tall-clean', 'tall-snatch')
  AND NOT EXISTS (SELECT 1 FROM aldebaran.movement_techniques t WHERE t.movement_id = m.id AND t.technique = 'MUSCLE');

INSERT INTO aldebaran.wod_movement_techniques (wod_movement_id, technique)
SELECT l.id, 'MUSCLE' FROM aldebaran.wod_movements l JOIN aldebaran.movements m ON m.id = l.movement_id
WHERE m.code IN ('tall-muscle-clean', 'tall-muscle-snatch');
UPDATE aldebaran.wod_movements l SET movement_id = t.id
FROM aldebaran.movements m, aldebaran.movements t
WHERE m.id = l.movement_id
  AND ((m.code = 'tall-muscle-clean' AND t.code = 'tall-clean') OR (m.code = 'tall-muscle-snatch' AND t.code = 'tall-snatch'));
INSERT INTO aldebaran.wod_scaled_line_techniques (wod_scaled_line_id, technique)
SELECT l.id, 'MUSCLE' FROM aldebaran.wod_scaled_lines l JOIN aldebaran.movements m ON m.id = l.movement_id
WHERE m.code IN ('tall-muscle-clean', 'tall-muscle-snatch');
UPDATE aldebaran.wod_scaled_lines l SET movement_id = t.id
FROM aldebaran.movements m, aldebaran.movements t
WHERE m.id = l.movement_id
  AND ((m.code = 'tall-muscle-clean' AND t.code = 'tall-clean') OR (m.code = 'tall-muscle-snatch' AND t.code = 'tall-snatch'));
INSERT INTO aldebaran.score_line_techniques (score_line_id, technique)
SELECT l.id, 'MUSCLE' FROM aldebaran.score_lines l JOIN aldebaran.movements m ON m.id = l.movement_id
WHERE m.code IN ('tall-muscle-clean', 'tall-muscle-snatch');
UPDATE aldebaran.score_lines l SET movement_id = t.id
FROM aldebaran.movements m, aldebaran.movements t
WHERE m.id = l.movement_id
  AND ((m.code = 'tall-muscle-clean' AND t.code = 'tall-clean') OR (m.code = 'tall-muscle-snatch' AND t.code = 'tall-snatch'));
DELETE FROM aldebaran.movement_records r USING aldebaran.movements m
WHERE m.id = r.movement_id AND m.code IN ('tall-muscle-clean', 'tall-muscle-snatch');
DELETE FROM aldebaran.movements WHERE code IN ('tall-muscle-clean', 'tall-muscle-snatch');

-- 4. A shrug is no high-hang start: the names leave (a high-hang pull keeps its own words)
DELETE FROM aldebaran.movement_usual_names WHERE name_en IN ('Clean Shrug', 'Snatch Shrug');
