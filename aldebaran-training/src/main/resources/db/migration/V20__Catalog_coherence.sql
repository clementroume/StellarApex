-- Lot E, phase 5 quater: catalog values that let the WOD editor write a nonsense leave the catalog (audit of
-- 2026-12-04, docs-private/catalogue). A deadlift starts from the floor (no hang start), its conventional stance is the
-- base; a suitcase deadlift with two dumbbells is a dumbbell deadlift; a run holds no overhead load; a lunge alternates
-- by nature; handstand push-up plates are its deficit (DEFICIT); a pistol to a box is the BOX technique; an inverted
-- row's bar is a support, not a load; a slam ball is the implement of the slam. Lines holding a removed value lose it.

DELETE FROM aldebaran.movement_techniques t
USING aldebaran.movements m
WHERE m.id = t.movement_id
  AND ((m.name = 'Deadlift' AND t.technique IN ('HANG', 'HIGH_HANG', 'CONVENTIONAL'))
    OR (m.name = 'Suitcase Deadlift' AND t.technique = 'DOUBLE')
    OR (m.name = 'Running' AND t.technique = 'OVERHEAD')
    OR (m.name = 'Lunge' AND t.technique = 'ALTERNATING'));

DELETE FROM aldebaran.movement_equipment e
USING aldebaran.movements m
WHERE m.id = e.movement_id
  AND ((m.name = 'Handstand Push-up' AND e.equipment = 'PLATES')
    OR (m.name = 'Pistol Squat' AND e.equipment = 'BOX')
    OR (m.name = 'Inverted Row' AND e.equipment = 'BARBELL'));

UPDATE aldebaran.movements SET implied_equipment = NULL WHERE name = 'Inverted Row';
UPDATE aldebaran.movements SET implied_equipment = 'SLAM_BALL'
WHERE name = 'Slam Ball' AND EXISTS (
    SELECT 1 FROM aldebaran.movement_equipment e WHERE e.movement_id = movements.id AND e.equipment = 'SLAM_BALL');

DELETE FROM aldebaran.movement_usual_names
WHERE name_en IN ('Conventional Deadlift', 'Kettlebell Squat Clean');

-- WOD, Scaled and score lines
DELETE FROM aldebaran.wod_movement_techniques t
USING aldebaran.wod_movements l, aldebaran.movements m
WHERE l.id = t.wod_movement_id AND m.id = l.movement_id
  AND ((m.name = 'Deadlift' AND t.technique IN ('HANG', 'HIGH_HANG', 'CONVENTIONAL'))
    OR (m.name = 'Suitcase Deadlift' AND t.technique = 'DOUBLE')
    OR (m.name = 'Running' AND t.technique = 'OVERHEAD')
    OR (m.name = 'Lunge' AND t.technique = 'ALTERNATING'));
DELETE FROM aldebaran.wod_scaled_line_techniques t
USING aldebaran.wod_scaled_lines l, aldebaran.movements m
WHERE l.id = t.wod_scaled_line_id AND m.id = l.movement_id
  AND ((m.name = 'Deadlift' AND t.technique IN ('HANG', 'HIGH_HANG', 'CONVENTIONAL'))
    OR (m.name = 'Suitcase Deadlift' AND t.technique = 'DOUBLE')
    OR (m.name = 'Running' AND t.technique = 'OVERHEAD')
    OR (m.name = 'Lunge' AND t.technique = 'ALTERNATING'));
DELETE FROM aldebaran.score_line_techniques t
USING aldebaran.score_lines l, aldebaran.movements m
WHERE l.id = t.score_line_id AND m.id = l.movement_id
  AND ((m.name = 'Deadlift' AND t.technique IN ('HANG', 'HIGH_HANG', 'CONVENTIONAL'))
    OR (m.name = 'Suitcase Deadlift' AND t.technique = 'DOUBLE')
    OR (m.name = 'Running' AND t.technique = 'OVERHEAD')
    OR (m.name = 'Lunge' AND t.technique = 'ALTERNATING'));

DELETE FROM aldebaran.wod_movement_equipment e
USING aldebaran.wod_movements l, aldebaran.movements m
WHERE l.id = e.wod_movement_id AND m.id = l.movement_id
  AND ((m.name = 'Handstand Push-up' AND e.equipment = 'PLATES')
    OR (m.name = 'Pistol Squat' AND e.equipment = 'BOX')
    OR (m.name = 'Inverted Row' AND e.equipment = 'BARBELL'));
DELETE FROM aldebaran.wod_scaled_line_equipment e
USING aldebaran.wod_scaled_lines l, aldebaran.movements m
WHERE l.id = e.wod_scaled_line_id AND m.id = l.movement_id
  AND ((m.name = 'Handstand Push-up' AND e.equipment = 'PLATES')
    OR (m.name = 'Pistol Squat' AND e.equipment = 'BOX')
    OR (m.name = 'Inverted Row' AND e.equipment = 'BARBELL'));
DELETE FROM aldebaran.score_line_equipment e
USING aldebaran.score_lines l, aldebaran.movements m
WHERE l.id = e.score_line_id AND m.id = l.movement_id
  AND ((m.name = 'Handstand Push-up' AND e.equipment = 'PLATES')
    OR (m.name = 'Pistol Squat' AND e.equipment = 'BOX')
    OR (m.name = 'Inverted Row' AND e.equipment = 'BARBELL'));
