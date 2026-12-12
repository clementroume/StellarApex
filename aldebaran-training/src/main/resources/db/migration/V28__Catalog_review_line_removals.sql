-- Lot E bis: lines the reviewed catalog removed from 8 WODs (merged into one line, a duplicate, or a buy-in
-- written as a standard). The repeatable catalog files update WOD lines in place by (WOD code, order) and never
-- delete one: the lines past the reviewed ones leave here. Matched by stable code, kept when the WOD has scores
-- (their sets reference the lines), nothing to do on a blank database.
DELETE FROM wod_movements wm
USING wods w,
      (VALUES ('gale-force', 4), ('jason', 3), ('jason', 4), ('jason', 5), ('jason', 6), ('jason', 7), ('jason', 8),
              ('jbo', 3), ('jonathon-farmer', 8), ('josh', 3), ('josh', 4), ('josh', 5), ('josh', 6),
              ('peyton', 4), ('tommy-v', 3), ('tommy-v', 4), ('tommy-v', 5), ('tommy-v', 6), ('whitt', 4))
          AS removed(code, order_index)
WHERE wm.wod_id = w.id
  AND w.code = removed.code
  AND wm.order_index = removed.order_index
  AND NOT EXISTS (SELECT 1 FROM scores s WHERE s.wod_id = w.id);
