-- A team score done in a deleted box on a surviving WOD (public, personal) is kept without a
-- box, like its members' scores (D315): the team's box becomes nullable.

ALTER TABLE score_teams
    ALTER COLUMN gym_id DROP NOT NULL;
