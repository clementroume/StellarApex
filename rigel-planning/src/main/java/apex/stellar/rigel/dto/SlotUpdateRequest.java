package apex.stellar.rigel.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;

/**
 * Changes to one class (PATCH: a null field is left as is). Time, duration and capacity only before
 * the class starts; the coach at any time (correction afterwards).
 *
 * @param startTime New local start time.
 * @param durationMinutes New duration.
 * @param capacity New places (may go under the booked count: the booked stay).
 * @param coachId New coach.
 * @param removeCoach Removes the coach (coachId ignored).
 * @param note Note shown on the class (200 characters at most; blank removes it).
 */
public record SlotUpdateRequest(
    LocalTime startTime,
    @Min(value = 15, message = "{validation.slot.duration.range}")
        @Max(value = 240, message = "{validation.slot.duration.range}")
        Integer durationMinutes,
    @Min(value = 1, message = "{validation.slot.capacity.range}")
        @Max(value = 200, message = "{validation.slot.capacity.range}")
        Integer capacity,
    Long coachId,
    boolean removeCoach,
    @Size(max = 200, message = "{validation.slot.note.size}") String note) {}
