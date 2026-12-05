-- Lot E, audit 4.2: For Load sets of several movements are never scored by their best set (it would mix
-- movements); they become a total (LOAD = sum of each line's best complete set), like a CrossFit Total.

CREATE TEMPORARY TABLE multi_line_sets ON COMMIT DROP AS
SELECT w.id
FROM aldebaran.wods w
WHERE w.wod_type = 'FOR_LOAD'
  AND w.structure IN ('SETS', 'SCHEME')
  AND w.score_type = 'WEIGHT'
  AND (SELECT count(*) FROM aldebaran.wod_movements m WHERE m.wod_id = w.id) > 1;

UPDATE aldebaran.wods SET score_type = 'LOAD' WHERE id IN (SELECT id FROM multi_line_sets);

-- Scores: the sum of each line's heaviest complete set, else the load entered
UPDATE aldebaran.scores s
SET total_load_kg = coalesce(
      (SELECT sum(best)
       FROM (SELECT max(ss.weight_kg) AS best
             FROM aldebaran.score_sets ss
             WHERE ss.score_id = s.id AND ss.completed AND ss.reps > 0 AND ss.weight_kg IS NOT NULL
             GROUP BY ss.wod_movement_id) lines),
      s.max_weight_kg),
    max_weight_kg = NULL
WHERE s.wod_id IN (SELECT id FROM multi_line_sets);
