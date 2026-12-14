package apex.stellar.sol.events.contract;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * A class a member was booked on or waiting for was cancelled by the box: Antares notifies them.
 * One event per member (D296).
 *
 * @param userId The member.
 * @param gymId The box.
 * @param slotId The class.
 * @param date Local day of the class.
 * @param startTime Local start time.
 * @param trackName The class's track.
 * @param note Why, as written by the box, or null.
 * @param waitlisted Whether the member was only waiting (not booked).
 */
public record SlotCancelledForMember(
    long userId,
    long gymId,
    long slotId,
    LocalDate date,
    LocalTime startTime,
    String trackName,
    String note,
    boolean waitlisted) {}
