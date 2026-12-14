package apex.stellar.rigel.dto;

import apex.stellar.rigel.model.enums.SessionLink;
import apex.stellar.rigel.model.enums.SlotStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * A dated class. Times are shown in the box's local time ({@code date}, {@code startTime}), never
 * converted to the browser's zone.
 *
 * @param id Id.
 * @param gymId Box.
 * @param track Its track.
 * @param recurringSlotId Recurring-week row, or null for a one-off.
 * @param date Local day.
 * @param startTime Local start time.
 * @param startsAt Start instant.
 * @param endsAt End instant.
 * @param durationMinutes Duration.
 * @param capacity Places.
 * @param booked Places taken.
 * @param coachId Coach, or null.
 * @param status SCHEDULED or CANCELLED.
 * @param note Note of the class (cancellation or exception), or null.
 * @param sessionId Linked Aldebaran session, or null.
 * @param sessionLink AUTO, MANUAL or NONE.
 * @param sessionTitle Title of the linked session (frame, read by every member), or null.
 * @param started Whether the class has begun.
 * @param bookingOpensOn First day a member books it for themselves.
 * @param myBooking The caller's booking, or null.
 * @param capabilities What the caller may do.
 */
public record SlotResponse(
    Long id,
    Long gymId,
    TrackResponse track,
    Long recurringSlotId,
    LocalDate date,
    LocalTime startTime,
    Instant startsAt,
    Instant endsAt,
    int durationMinutes,
    int capacity,
    long booked,
    Long coachId,
    SlotStatus status,
    String note,
    Long sessionId,
    SessionLink sessionLink,
    String sessionTitle,
    boolean started,
    LocalDate bookingOpensOn,
    BookingResponse myBooking,
    Capabilities capabilities) {

  /**
   * @param canBook Book it for oneself now.
   * @param canCancelBooking Cancel one's own booking now.
   * @param canManage Change, cancel or delete it ({@code MANAGE_SCHEDULE}).
   * @param canTakeAttendance Staff: attendance, add or remove a member.
   * @param canLink Link it to a session by hand ({@code WOD_WRITE}).
   */
  public record Capabilities(
      boolean canBook,
      boolean canCancelBooking,
      boolean canManage,
      boolean canTakeAttendance,
      boolean canLink) {}
}
