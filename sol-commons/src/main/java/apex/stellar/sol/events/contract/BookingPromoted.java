package apex.stellar.sol.events.contract;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * A member waiting for a full class was given a freed place (D292): Antares notifies them (in-app,
 * and by e-mail unless they turned planning e-mails off, D296-D297).
 *
 * @param userId The member.
 * @param gymId The box.
 * @param slotId The class.
 * @param date Local day of the class.
 * @param startTime Local start time of the class.
 * @param trackName The class's track (text of the box).
 * @param cancelUntil Box-local time until which cancelling is free, null without a deadline.
 * @param withdrawn Waitlist entries of the member withdrawn because they overlap this class.
 */
public record BookingPromoted(
    long userId,
    long gymId,
    long slotId,
    LocalDate date,
    LocalTime startTime,
    String trackName,
    LocalDateTime cancelUntil,
    List<ClassRef> withdrawn) {

  /**
   * A class named in a notification.
   *
   * @param slotId The class.
   * @param date Local day.
   * @param startTime Local start time.
   * @param trackName Its track.
   */
  public record ClassRef(long slotId, LocalDate date, LocalTime startTime, String trackName) {}
}
