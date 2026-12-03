package apex.stellar.aldebaran.model.enums;

/** When a relay team hands over to the next group (lot E, D198). */
public enum RelayHandover {
  // Each group does the whole WOD before the next one starts
  WHOLE_WOD,
  // After every set (line)
  EVERY_SET,
  // After every round
  EVERY_ROUND
}
