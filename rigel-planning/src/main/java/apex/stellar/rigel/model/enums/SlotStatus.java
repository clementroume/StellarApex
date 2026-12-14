package apex.stellar.rigel.model.enums;

/**
 * Status of a class (D265). Its phases (upcoming, started, finished) come from the clock; a
 * cancelled class stays listed, crossed out.
 */
public enum SlotStatus {
  SCHEDULED,
  CANCELLED
}
