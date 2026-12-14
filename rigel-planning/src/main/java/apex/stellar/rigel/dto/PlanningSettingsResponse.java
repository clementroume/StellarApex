package apex.stellar.rigel.dto;

/**
 * Planning settings of a box.
 *
 * @param gymId Box.
 * @param bookingWindowDays Days before a class its members can book it.
 * @param cancellationDeadlineMinutes Minutes before a class a cancellation is late (0 = none).
 * @param promotionMarginMinutes The waitlist stops this many minutes before the deadline.
 * @param noShowLimit Missed classes that block self-booking, or null when off.
 * @param noShowPeriodDays Sliding window of the missed classes, in days.
 * @param plansRequired Whether a member needs a plan to book for themselves (D294).
 * @param timeZone The box's zone (set in Antares, Ma box › Réglages, D267).
 * @param capabilities What the caller may do.
 */
public record PlanningSettingsResponse(
    Long gymId,
    int bookingWindowDays,
    int cancellationDeadlineMinutes,
    int promotionMarginMinutes,
    Integer noShowLimit,
    int noShowPeriodDays,
    boolean plansRequired,
    String timeZone,
    TrackResponse.Capabilities capabilities) {}
