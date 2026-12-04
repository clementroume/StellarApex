-- Lot E, phase 5 ter: a load position or two implements need a load they fit, written on the line or implied by
-- the movement. Lines written before the rule get the implement they meant: a kettlebell for a goblet squat, a
-- dumbbell for a farmer carry or two implements on a movement whose implied load is a barbell or nothing.

WITH fix AS (
  SELECT wm.id, CASE WHEN t.technique = 'GOBLET' THEN 'KETTLEBELL' ELSE 'DUMBBELL' END AS equipment
  FROM aldebaran.wod_movements wm
  JOIN aldebaran.movements m ON m.id = wm.movement_id
  JOIN aldebaran.wod_movement_techniques t ON t.wod_movement_id = wm.id
  WHERE t.technique IN ('GOBLET', 'FARMERS_CARRY', 'DOUBLE')
    AND COALESCE(m.implied_equipment, '') NOT IN ('DUMBBELL', 'KETTLEBELL')
    AND NOT EXISTS (SELECT 1 FROM aldebaran.wod_movement_equipment e WHERE e.wod_movement_id = wm.id)
)
INSERT INTO aldebaran.wod_movement_equipment (wod_movement_id, equipment)
SELECT DISTINCT ON (id) id, equipment FROM fix ORDER BY id, equipment DESC;

WITH fix AS (
  SELECT s.id, CASE WHEN t.technique = 'GOBLET' THEN 'KETTLEBELL' ELSE 'DUMBBELL' END AS equipment
  FROM aldebaran.wod_scaled_lines s
  JOIN aldebaran.movements m ON m.id = s.movement_id
  JOIN aldebaran.wod_scaled_line_techniques t ON t.wod_scaled_line_id = s.id
  WHERE t.technique IN ('GOBLET', 'FARMERS_CARRY', 'DOUBLE')
    AND COALESCE(m.implied_equipment, '') NOT IN ('DUMBBELL', 'KETTLEBELL')
    AND NOT EXISTS (SELECT 1 FROM aldebaran.wod_scaled_line_equipment e WHERE e.wod_scaled_line_id = s.id)
)
INSERT INTO aldebaran.wod_scaled_line_equipment (wod_scaled_line_id, equipment)
SELECT DISTINCT ON (id) id, equipment FROM fix ORDER BY id, equipment DESC;
