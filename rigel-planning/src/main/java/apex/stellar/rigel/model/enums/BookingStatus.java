package apex.stellar.rigel.model.enums;

/** Status of a booking; booking again reactivates the same row. */
public enum BookingStatus {
  BOOKED,
  /** Waiting for a place of a full class (D292). */
  WAITLISTED,
  CANCELLED,
  /** Still waiting when the class began: no place obtained. */
  EXPIRED
}
