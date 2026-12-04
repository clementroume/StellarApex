-- Lot E, phase 5 ter: the high / low bar positions of a back squat leave the catalog (too rare to offer in the
-- WOD editor). Their usual names go; a line still naming one keeps its back rack. Records are rebuilt from scores.
DELETE FROM movement_usual_names WHERE techniques ~ '(^| )(HIGH_BAR|LOW_BAR)( |$)';
DELETE FROM movement_techniques WHERE technique IN ('HIGH_BAR', 'LOW_BAR');

INSERT INTO wod_movement_techniques (wod_movement_id, technique)
SELECT DISTINCT t.wod_movement_id, 'BACK_RACK' FROM wod_movement_techniques t
WHERE t.technique IN ('HIGH_BAR', 'LOW_BAR')
  AND NOT EXISTS (SELECT 1 FROM wod_movement_techniques b
                  WHERE b.wod_movement_id = t.wod_movement_id AND b.technique = 'BACK_RACK');
DELETE FROM wod_movement_techniques WHERE technique IN ('HIGH_BAR', 'LOW_BAR');

INSERT INTO wod_movement_component_techniques (wod_movement_id, component_order, technique)
SELECT DISTINCT wod_movement_id, component_order, 'BACK_RACK'
FROM wod_movement_component_techniques WHERE technique IN ('HIGH_BAR', 'LOW_BAR')
ON CONFLICT DO NOTHING;
DELETE FROM wod_movement_component_techniques WHERE technique IN ('HIGH_BAR', 'LOW_BAR');

INSERT INTO wod_scaled_line_techniques (wod_scaled_line_id, technique)
SELECT DISTINCT wod_scaled_line_id, 'BACK_RACK' FROM wod_scaled_line_techniques WHERE technique IN ('HIGH_BAR', 'LOW_BAR')
ON CONFLICT DO NOTHING;
DELETE FROM wod_scaled_line_techniques WHERE technique IN ('HIGH_BAR', 'LOW_BAR');

INSERT INTO score_line_techniques (score_line_id, technique)
SELECT DISTINCT score_line_id, 'BACK_RACK' FROM score_line_techniques WHERE technique IN ('HIGH_BAR', 'LOW_BAR')
ON CONFLICT DO NOTHING;
DELETE FROM score_line_techniques WHERE technique IN ('HIGH_BAR', 'LOW_BAR');

-- Records keyed by a bar position: dropped, the next score write of the athlete rebuilds them
DELETE FROM movement_records WHERE variant_key ~ '(HIGH_BAR|LOW_BAR)';
