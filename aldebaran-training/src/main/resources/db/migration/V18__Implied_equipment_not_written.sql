-- Lot E, phase 5 ter: one written form per line. The equipment a movement implies (Squat → barbell with a load
-- position, Thruster → barbell, Wall-ball → medicine ball) is never written: lines that wrote it lose it
-- (`CatalogRules.normalize` does the same on every write). Display and records already ignored it.

WITH implied AS (
  SELECT wm.id AS line_id, m.implied_equipment AS equipment
  FROM aldebaran.wod_movements wm
  JOIN aldebaran.movements m ON m.id = wm.movement_id
  WHERE m.implied_equipment IS NOT NULL
    AND (NOT m.implied_requires_position OR EXISTS (
      SELECT 1 FROM aldebaran.wod_movement_techniques t
      WHERE t.wod_movement_id = wm.id
        AND t.technique IN ('FRONT_RACK', 'OVERHEAD', 'BEHIND_THE_NECK', 'BACK_RACK', 'BEAR_HUG', 'ZERCHER',
                            'ON_SHOULDER', 'OVER_SHOULDER', 'GOBLET', 'FARMERS_CARRY')))
)
DELETE FROM aldebaran.wod_movement_equipment e
USING implied i
WHERE e.wod_movement_id = i.line_id AND e.equipment = i.equipment;

WITH implied AS (
  SELECT s.id AS line_id, m.implied_equipment AS equipment
  FROM aldebaran.wod_scaled_lines s
  JOIN aldebaran.movements m ON m.id = s.movement_id
  WHERE m.implied_equipment IS NOT NULL
    AND (NOT m.implied_requires_position OR EXISTS (
      SELECT 1 FROM aldebaran.wod_scaled_line_techniques t
      WHERE t.wod_scaled_line_id = s.id
        AND t.technique IN ('FRONT_RACK', 'OVERHEAD', 'BEHIND_THE_NECK', 'BACK_RACK', 'BEAR_HUG', 'ZERCHER',
                            'ON_SHOULDER', 'OVER_SHOULDER', 'GOBLET', 'FARMERS_CARRY')))
)
DELETE FROM aldebaran.wod_scaled_line_equipment e
USING implied i
WHERE e.wod_scaled_line_id = i.line_id AND e.equipment = i.equipment;

WITH implied AS (
  SELECT l.id AS line_id, m.implied_equipment AS equipment
  FROM aldebaran.score_lines l
  JOIN aldebaran.movements m ON m.id = l.movement_id
  WHERE m.implied_equipment IS NOT NULL
    AND (NOT m.implied_requires_position OR EXISTS (
      SELECT 1 FROM aldebaran.score_line_techniques t
      WHERE t.score_line_id = l.id
        AND t.technique IN ('FRONT_RACK', 'OVERHEAD', 'BEHIND_THE_NECK', 'BACK_RACK', 'BEAR_HUG', 'ZERCHER',
                            'ON_SHOULDER', 'OVER_SHOULDER', 'GOBLET', 'FARMERS_CARRY')))
)
DELETE FROM aldebaran.score_line_equipment e
USING implied i
WHERE e.score_line_id = i.line_id AND e.equipment = i.equipment;
