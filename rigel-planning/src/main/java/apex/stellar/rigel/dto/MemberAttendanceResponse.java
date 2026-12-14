package apex.stellar.rigel.dto;

import java.time.LocalDate;

/**
 * One member's attendance in a box over a period (staff, D298).
 *
 * @param userId The member (names from Antares).
 * @param present Classes done in the period.
 * @param absent Absences in the period.
 * @param lateCancels Late cancellations in the period.
 * @param lastClass Day of their last class done in the box, ever; null when never.
 * @param planName Their plan today, or null.
 */
public record MemberAttendanceResponse(
    Long userId,
    int present,
    int absent,
    int lateCancels,
    LocalDate lastClass,
    String planName) {}
