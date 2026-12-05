package apex.stellar.aldebaran.model.enums;

/** How a team WOD's score is computed from its members (lot E, D198). */
public enum TeamScoreMode {
  // Sum of each member's best (e.g. the best clean and jerk of each)
  SUM_OF_MEMBER_BESTS,
  // Total load lifted by the team
  TOTAL_LOAD_LIFTED,
  // Sum of the times of the relay groups
  SUM_OF_GROUP_TIMES
}
