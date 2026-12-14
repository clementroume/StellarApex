package apex.stellar.rigel.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * A member's missed classes in one box (D293): facts and the box's rule, no judgement.
 *
 * @param gymId The box.
 * @param noShowLimit Missed classes that block self-booking, or null when the box blocks nobody.
 * @param noShowPeriodDays Sliding window counted, in days.
 * @param counted Missed classes not excused in the window.
 * @param blockedUntil First day the member books again, or null when not blocked.
 * @param missed The missed classes of the last 90 days, latest first, excused ones included.
 */
public record MissedClassesResponse(
    Long gymId,
    Integer noShowLimit,
    int noShowPeriodDays,
    long counted,
    LocalDate blockedUntil,
    List<MissedClassResponse> missed) {}
