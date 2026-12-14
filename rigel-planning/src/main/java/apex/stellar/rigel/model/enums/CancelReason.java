package apex.stellar.rigel.model.enums;

/** Why a booking was cancelled. */
public enum CancelReason {
  ATHLETE,
  STAFF,
  SLOT_CANCELLED,
  MEMBERSHIP_ENDED,
  /** Waitlist entry withdrawn: the member got a place in an overlapping class (D292). */
  PROMOTED_ELSEWHERE
}
