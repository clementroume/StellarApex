package apex.stellar.rigel.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * A class of the recurring week to create, or its new values from a day.
 *
 * @param trackId Track of the class.
 * @param dayOfWeek ISO day (1 = Monday).
 * @param startTime Local start time in the box's zone.
 * @param durationMinutes Duration, 15 to 240 minutes.
 * @param capacity Places, 1 to 200.
 * @param coachId Coach (Owner or Coach of the box), or null.
 * @param validFrom First day (creation only; an update takes {@code ?from=}). Today when omitted.
 */
public record RecurringSlotRequest(
    @NotNull(message = "{validation.slot.track.required}") Long trackId,
    @NotNull(message = "{validation.slot.dayOfWeek.range}")
        @Min(value = 1, message = "{validation.slot.dayOfWeek.range}")
        @Max(value = 7, message = "{validation.slot.dayOfWeek.range}")
        Integer dayOfWeek,
    @NotNull(message = "{validation.slot.startTime.required}") LocalTime startTime,
    @NotNull(message = "{validation.slot.duration.range}")
        @Min(value = 15, message = "{validation.slot.duration.range}")
        @Max(value = 240, message = "{validation.slot.duration.range}")
        Integer durationMinutes,
    @NotNull(message = "{validation.slot.capacity.range}")
        @Min(value = 1, message = "{validation.slot.capacity.range}")
        @Max(value = 200, message = "{validation.slot.capacity.range}")
        Integer capacity,
    Long coachId,
    LocalDate validFrom) {}
