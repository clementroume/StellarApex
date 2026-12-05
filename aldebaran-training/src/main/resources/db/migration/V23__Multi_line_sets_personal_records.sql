-- Lot E, review of V22: the scores V22 moved to a total kept the PR flag of their best set. Each athlete's PR on
-- those WODs is recomputed as ScoreRanking does: scaling tier first (RX, official Scaled, own Scaled), then the
-- heaviest total (none last); equal scores keep the oldest.

WITH ranked AS (
    SELECT s.id,
           row_number() OVER (
               PARTITION BY s.wod_id, s.user_id
               ORDER BY CASE WHEN s.scaling = 'RX' THEN 2 WHEN s.scaled_official THEN 1 ELSE 0 END DESC,
                        s.total_load_kg DESC NULLS LAST,
                        s.id) AS position
    FROM aldebaran.scores s
    JOIN aldebaran.wods w ON w.id = s.wod_id
    WHERE w.wod_type = 'FOR_LOAD'
      AND w.structure IN ('SETS', 'SCHEME')
      AND w.score_type = 'LOAD'
      AND (SELECT count(*) FROM aldebaran.wod_movements m WHERE m.wod_id = w.id) > 1)
UPDATE aldebaran.scores s
SET is_personal_record = (r.position = 1)
FROM ranked r
WHERE s.id = r.id
  AND s.is_personal_record IS DISTINCT FROM (r.position = 1);
