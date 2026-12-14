package apex.stellar.rigel.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * A one-off class.
 *
 * @param trackId Track.
 * @param date Local day.
 * @param startTime Local start time.
 * @param durationMinutes Duration, 15 to 240 minutes.
 * @param capacity Places, 1 to 200.
 * @param coachId Coach, or null.
 */
public record SlotRequest(
    @NotNull(message = "{validation.slot.track.required}") Long trackId,
    @NotNull(message = "{validation.slot.date.required}") LocalDate date,
    @NotNull(message = "{validation.slot.startTime.required}") LocalTime startTime,
    @NotNull(message = "{validation.slot.duration.range}")
        @Min(value = 15, message = "{validation.slot.duration.range}")
        @Max(value = 240, message = "{validation.slot.duration.range}")
        Integer durationMinutes,
    @NotNull(message = "{validation.slot.capacity.range}")
        @Min(value = 1, message = "{validation.slot.capacity.range}")
        @Max(value = 200, message = "{validation.slot.capacity.range}")
        Integer capacity,
    Long coachId) {}
