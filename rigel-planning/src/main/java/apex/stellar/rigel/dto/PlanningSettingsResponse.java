package apex.stellar.rigel.dto;

/**
 * Planning settings of a box.
 *
 * @param gymId Box.
 * @param bookingWindowDays Days before a class its members can book it.
 * @param timeZone The box's zone (set in Antares, Ma box › Réglages, D267).
 * @param capabilities What the caller may do.
 */
public record PlanningSettingsResponse(
    Long gymId, int bookingWindowDays, String timeZone, TrackResponse.Capabilities capabilities) {}
