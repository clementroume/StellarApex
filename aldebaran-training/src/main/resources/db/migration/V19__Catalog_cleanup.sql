-- Lot E, phase 5 ter (R9): values the editor never offers leave the catalog. Squat ALTERNATING had no meaning;
-- Deadlift ONE_ARM duplicated the Suitcase Deadlift. The WEIGHT and BATTLE_ROPE equipment and the DEAD_STOP technique,
-- allowed by no movement, leave the code: any row left is removed.

DELETE FROM aldebaran.movement_techniques t
USING aldebaran.movements m
WHERE m.id = t.movement_id
  AND ((m.name = 'Squat' AND t.technique = 'ALTERNATING') OR (m.name = 'Deadlift' AND t.technique = 'ONE_ARM'));

DELETE FROM aldebaran.movement_equipment WHERE equipment IN ('WEIGHT', 'BATTLE_ROPE');
DELETE FROM aldebaran.movement_techniques WHERE technique = 'DEAD_STOP';
DELETE FROM aldebaran.wod_movement_equipment WHERE equipment IN ('WEIGHT', 'BATTLE_ROPE');
DELETE FROM aldebaran.wod_movement_techniques WHERE technique = 'DEAD_STOP';
DELETE FROM aldebaran.wod_scaled_line_equipment WHERE equipment IN ('WEIGHT', 'BATTLE_ROPE');
DELETE FROM aldebaran.wod_scaled_line_techniques WHERE technique = 'DEAD_STOP';
DELETE FROM aldebaran.score_line_equipment WHERE equipment IN ('WEIGHT', 'BATTLE_ROPE');
DELETE FROM aldebaran.score_line_techniques WHERE technique = 'DEAD_STOP';
DELETE FROM aldebaran.wod_movement_component_techniques WHERE technique = 'DEAD_STOP';
