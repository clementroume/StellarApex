package apex.stellar.antares.dto;

/**
 * Type and time zone of a gym, for the internal API used by Aldebaran and Rigel.
 *
 * @param programming Whether the gym is a virtual programming (no competition, no WOD copies, no
 *     planning).
 * @param timeZone IANA time zone of the gym (D267).
 */
public record GymTypeResponse(boolean programming, String timeZone) {}
