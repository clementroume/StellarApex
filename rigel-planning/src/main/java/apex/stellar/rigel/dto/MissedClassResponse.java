package apex.stellar.rigel.dto;

import apex.stellar.rigel.model.enums.MissedKind;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * A missed class of a member (D293).
 *
 * @param slotId The class.
 * @param date Its local day.
 * @param startTime Its local start.
 * @param trackName Its track.
 * @param kind Absent or late cancellation.
 * @param excused Excused by staff: never counted.
 */
public record MissedClassResponse(
    Long slotId,
    LocalDate date,
    LocalTime startTime,
    String trackName,
    MissedKind kind,
    boolean excused) {}
