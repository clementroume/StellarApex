package apex.stellar.aldebaran.model.enums;

/** A structure field of a WOD, allowed or required by its format profile (lot E, phase 5 bis). */
public enum FormatField {
  // Rounds of a For Time / Max reps WOD
  ROUNDS,
  // Rest between rounds, sets or intervals
  REST,
  // Work of an interval (Tabata, intervals)
  WORK,
  // Time cap (For Time, For Load), or duration (AMRAP)
  TIME_CAP,
  // Every X seconds (EMOM)
  EMOM_INTERVAL,
  // Number of intervals (EMOM, Tabata, intervals)
  EMOM_ROUNDS,
  // Ascending ladder: start and step
  LADDER,
  // Ascending ladder: last rung
  LADDER_END,
  // Reps of one AMRAP round
  REPS_PER_ROUND,
  // N of an "N RM" test
  REP_MAX,
  // Attempts per lift (competition max)
  ATTEMPTS,
  // EMOM in rotation: one line per interval in turn (audit 10.4)
  ROTATION
}
