package apex.stellar.rigel.dto;

import apex.stellar.rigel.model.enums.Attendance;
import apex.stellar.rigel.model.enums.BookingSource;
import apex.stellar.rigel.model.enums.BookingStatus;
import apex.stellar.rigel.model.enums.CancelReason;

/**
 * A booking of a class (names come from Antares {@code POST /users/display-names}).
 *
 * @param userId Member.
 * @param status BOOKED, WAITLISTED, CANCELLED or EXPIRED (still waiting when the class began).
 * @param cancelReason Why cancelled, or null.
 * @param source Who booked (WAITLIST: place given from the waitlist).
 * @param attendance Attendance taken, or null.
 * @param presumedPresent Booked, class started, attendance not taken (D266).
 * @param waitlistPosition Rank in the waitlist (1 = next), or null when not waiting.
 * @param lateCancel Cancelled by the member after the deadline (D291).
 * @param excused A missed class excused by staff (D293).
 * @param leftWaitlist Cancelled while the member was only waiting (D312): a waitlist entry left by
 *     the member or removed by the box, never a booked place, never a missed class.
 */
public record BookingResponse(
    Long userId,
    BookingStatus status,
    CancelReason cancelReason,
    BookingSource source,
    Attendance attendance,
    boolean presumedPresent,
    Integer waitlistPosition,
    boolean lateCancel,
    boolean excused,
    boolean leftWaitlist) {}
