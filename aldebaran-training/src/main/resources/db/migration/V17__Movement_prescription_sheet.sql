-- Lot E, phase 5 ter: the prescription sheet of a movement, what a WOD line of it may prescribe (crossed with the
-- format profile, checked by Aldebaran, read by the WOD editor). Quantities are written in order, the usual one
-- first; "max" is never listed (as many as possible of any of them). A usual name may give its own order.

ALTER TABLE movements
  ADD COLUMN quantities  VARCHAR(60) NOT NULL DEFAULT 'REPS TIME',
  ADD COLUMN height_kind VARCHAR(10),
  ADD COLUMN advancing   BOOLEAN     NOT NULL DEFAULT FALSE,
  ADD CONSTRAINT chk_movements_height_kind CHECK (height_kind IN ('BOX', 'TARGET'));

ALTER TABLE movement_usual_names
  ADD COLUMN quantities VARCHAR(60) NOT NULL DEFAULT '';

-- Families
UPDATE movements SET quantities = 'CALORIES DISTANCE TIME' WHERE category = 'CARDIO_MACHINES';
UPDATE movements SET quantities = 'DISTANCE TIME' WHERE category IN ('CARRY', 'SLED');

-- Movements done over a distance or held
UPDATE movements SET quantities = 'DISTANCE TIME REPS' WHERE name = 'Running';
UPDATE movements SET quantities = 'DISTANCE TIME' WHERE name = 'Swimming';
UPDATE movements SET quantities = 'TIME' WHERE name IN ('Plank', 'L-Sit', 'Dead Hang', 'Back Scale', 'Front Scale');
UPDATE movements SET quantities = 'TIME REPS' WHERE name IN ('Hollow Position', 'Arch Position');
UPDATE movements SET quantities = 'TIME DISTANCE REPS' WHERE name = 'Handstand';
UPDATE movements SET quantities = 'DISTANCE REPS TIME'
  WHERE name IN ('Bear Crawl', 'Crab Walk', 'Alligator Walk', 'Inchworm', 'Broad Jump');
UPDATE movements SET quantities = 'REPS DISTANCE TIME' WHERE name = 'Lunge';

-- Heights: a plyo box or a target
UPDATE movements SET height_kind = 'BOX' WHERE name IN ('Box Jump', 'Box Step-up', 'Burpee Box Jump');
UPDATE movements SET height_kind = 'TARGET' WHERE name IN ('Wall-ball Shot', 'Rope Climb');

-- One rep per distance (17.2 lunges, handstand walk segments)
UPDATE movements SET advancing = TRUE
  WHERE name IN ('Lunge', 'Handstand', 'Bear Crawl', 'Crab Walk', 'Alligator Walk', 'Inchworm', 'Broad Jump');

-- Usual names whose usual quantity differs from their movement's
UPDATE movement_usual_names SET quantities = 'REPS TIME' WHERE name_en IN ('Hollow Rock', 'Arch Rock');
UPDATE movement_usual_names SET quantities = 'TIME' WHERE name_en IN ('Hollow Hold', 'Arch Hold', 'Handstand Hold');
UPDATE movement_usual_names SET quantities = 'DISTANCE TIME' WHERE name_en = 'Handstand Walk';
UPDATE movement_usual_names SET quantities = 'REPS' WHERE name_en = 'Handstand Pirouette';
UPDATE movement_usual_names SET quantities = 'REPS DISTANCE TIME' WHERE name_en = 'Shuttle Run';
UPDATE movement_usual_names SET quantities = 'DISTANCE REPS TIME' WHERE name_en LIKE '%Walking Lunge';
