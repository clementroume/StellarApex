package apex.stellar.rigel.dto;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * A class of the recurring week.
 *
 * @param id Id.
 * @param gymId Box.
 * @param trackId Track.
 * @param dayOfWeek ISO day (1 = Monday).
 * @param startTime Local start time.
 * @param durationMinutes Duration.
 * @param capacity Places.
 * @param coachId Coach, or null.
 * @param validFrom First day.
 * @param validUntil Last day, or null.
 * @param capabilities What the caller may do.
 */
public record RecurringSlotResponse(
    Long id,
    Long gymId,
    Long trackId,
    int dayOfWeek,
    LocalTime startTime,
    int durationMinutes,
    int capacity,
    Long coachId,
    LocalDate validFrom,
    LocalDate validUntil,
    TrackResponse.Capabilities capabilities) {}
