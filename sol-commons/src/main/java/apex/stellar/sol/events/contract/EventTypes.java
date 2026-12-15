package apex.stellar.sol.events.contract;

/**
 * The event types exchanged between services (contracts v1, D268): {@code
 * <producer>.<aggregate>.<fact>}, also the routing keys. Each has its payload record in this
 * package; payloads carry identifiers and facts only, never personal data.
 */
public final class EventTypes {

  /** Aldebaran → Rigel: a session of a physical box was created or changed: {@link SessionUpserted}. */
  public static final String SESSION_UPSERTED = "aldebaran.session.upserted";

  /** Aldebaran → Rigel: a session of a physical box was deleted: {@link SessionDeleted}. */
  public static final String SESSION_DELETED = "aldebaran.session.deleted";

  /** Rigel → Aldebaran: the classes linked to a session changed: {@link SessionSlotsChanged}. */
  public static final String SESSION_SLOTS_CHANGED = "rigel.session.slots-changed";

  /** Rigel → Aldebaran: an athlete took part in a linked class: {@link ParticipationConfirmed}. */
  public static final String PARTICIPATION_CONFIRMED = "rigel.participation.confirmed";

  /** Rigel → Aldebaran: an athlete no longer takes part: {@link ParticipationRevoked}. */
  public static final String PARTICIPATION_REVOKED = "rigel.participation.revoked";

  /** Antares → Rigel: a membership stopped being usable: {@link MembershipEnded}. */
  public static final String MEMBERSHIP_ENDED = "antares.membership.ended";

  /** Antares → Aldebaran, Rigel: a gym's time zone changed: {@link GymZoneChanged}. */
  public static final String GYM_ZONE_CHANGED = "antares.gym.zone-changed";

  /** Antares → Aldebaran, Rigel: a gym was deleted, its data goes too: {@link GymDeleted}. */
  public static final String GYM_DELETED = "antares.gym.deleted";

  /** Rigel → Antares: a member waiting got a place: {@link BookingPromoted}. */
  public static final String BOOKING_PROMOTED = "rigel.booking.promoted";

  /** Rigel → Antares: a class of a member was cancelled: {@link SlotCancelledForMember}. */
  public static final String SLOT_CANCELLED_FOR_MEMBER = "rigel.slot.cancelled-for-member";

  /** Rigel → Antares: a place freed after the promotion ended: {@link PlaceFreedForMember}. */
  public static final String PLACE_FREED = "rigel.slot.place-freed";

  private EventTypes() {}
}
