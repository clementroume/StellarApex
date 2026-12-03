package apex.stellar.aldebaran.model.enums;

/** How a WOD's score is made (lot E, D198). */
public enum ScoreMode {
  // The score as its score type says (time, reps, load...)
  NORMAL,
  // The sum of the time of each round (rest not counted); the entry asks a time per round
  SUM_OF_ROUND_TIMES
}
