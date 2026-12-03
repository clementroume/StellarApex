package apex.stellar.aldebaran.model.enums;

/** Where the reps of a line come from in a format (lot E, phase 5 bis). */
public enum LineReps {
  // Written on the line (Cindy: 5 pull-ups)
  LINE,
  // From the WOD: scheme, ladder or N RM (a line may keep a fixed quantity, the 400 m between rounds)
  WOD,
  // No count: max effort over a set time (Tabata, max reps)
  NONE
}
