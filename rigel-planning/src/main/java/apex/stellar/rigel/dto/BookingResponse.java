package apex.stellar.rigel.dto;

import apex.stellar.rigel.model.enums.Attendance;
import apex.stellar.rigel.model.enums.BookingSource;
import apex.stellar.rigel.model.enums.BookingStatus;
import apex.stellar.rigel.model.enums.CancelReason;

/**
 * A booking of a class (names come from Antares {@code POST /users/display-names}).
 *
 * @param userId Member.
 * @param status BOOKED or CANCELLED.
 * @param cancelReason Why cancelled, or null.
 * @param source Who booked.
 * @param attendance Attendance taken, or null.
 * @param presumedPresent Booked, class started, attendance not taken (D266).
 */
public record BookingResponse(
    Long userId,
    BookingStatus status,
    CancelReason cancelReason,
    BookingSource source,
    Attendance attendance,
    boolean presumedPresent) {}
