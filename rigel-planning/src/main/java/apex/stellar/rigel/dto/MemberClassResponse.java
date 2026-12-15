package apex.stellar.rigel.dto;

import apex.stellar.rigel.model.enums.Attendance;
import apex.stellar.rigel.model.enums.BookingStatus;
import apex.stellar.rigel.model.enums.CancelReason;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * One class of a member's planning sheet (staff, D298).
 *
 * @param slotId The class.
 * @param date Local day.
 * @param startTime Local start.
 * @param trackName Its track.
 * @param status Booked, waiting, cancelled or expired.
 * @param attendance Marked attendance, null when not marked (presumed present once started).
 * @param cancelReason Why it was cancelled, or null.
 * @param lateCancel Cancelled after the deadline.
 * @param excused Missed class excused by staff.
 * @param started Whether the class began.
 * @param leftWaitlist A waitlist entry left by the member or removed by the box (D312).
 */
public record MemberClassResponse(
    Long slotId,
    LocalDate date,
    LocalTime startTime,
    String trackName,
    BookingStatus status,
    Attendance attendance,
    CancelReason cancelReason,
    boolean lateCancel,
    boolean excused,
    boolean started,
    boolean leftWaitlist) {}
