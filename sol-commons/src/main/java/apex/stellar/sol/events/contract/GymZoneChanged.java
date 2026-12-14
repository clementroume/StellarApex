package apex.stellar.sol.events.contract;

/**
 * A box's time zone changed (D267): caches are emptied, Rigel moves future classes at constant
 * local time.
 *
 * @param gymId The box.
 * @param timeZone New IANA zone.
 */
public record GymZoneChanged(long gymId, String timeZone) {}
