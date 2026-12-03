package apex.stellar.aldebaran.model.enums;

/** What a WOD line asks to do, allowed by the format profile (lot E, phase 5 bis). */
public enum LineQuantity {
  REPS,
  // As many reps as possible (maxReps)
  MAX,
  CALORIES,
  DISTANCE,
  // A duration (hold, station)
  TIME
}
