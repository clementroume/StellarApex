package apex.stellar.sol.events.contract;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * A place freed in a class after its automatic promotion ended (D292 §3.4): it is open to anyone,
 * and each member still waiting is told so. One event per waiting member.
 *
 * @param userId The member waiting.
 * @param gymId The box.
 * @param slotId The class.
 * @param date Local day of the class.
 * @param startTime Local start time.
 * @param trackName The class's track.
 */
public record PlaceFreedForMember(
    long userId, long gymId, long slotId, LocalDate date, LocalTime startTime, String trackName) {}
