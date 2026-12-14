package apex.stellar.rigel.model.enums;

/** Who made a booking: the athlete, staff before the class, or staff for a walk-in. */
public enum BookingSource {
  ATHLETE,
  STAFF,
  WALK_IN,
  /** Place given from the waitlist (D292). */
  WAITLIST
}
