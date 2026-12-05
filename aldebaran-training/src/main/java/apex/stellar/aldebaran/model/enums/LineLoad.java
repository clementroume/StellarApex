package apex.stellar.aldebaran.model.enums;

/** How a WOD line prescribes its load; a line uses one at most (lot E, phase 5 bis). */
public enum LineLoad {
  // weight / weightFemale
  FIXED,
  // percentOfRm (+ rmReps)
  PERCENT,
  // bodyweightRatio
  BODYWEIGHT
}
