package apex.stellar.rigel.service;

import apex.stellar.rigel.dto.AttendanceFigures;
import apex.stellar.rigel.model.enums.Attendance;
import apex.stellar.rigel.model.enums.BookingStatus;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Attendance figures of past classes (D298): planned (booked) against done (present). Pure: no
 * Spring, no database. "Present" = booked and not marked absent (presumed present, D266).
 */
public final class AttendanceStats {

  private AttendanceStats() {}

  /**
   * A past class.
   *
   * @param slotId The class.
   * @param trackId Its track.
   * @param date Local day.
   * @param startTime Local start.
   * @param capacity Places offered.
   */
  record ClassFact(Long slotId, Long trackId, LocalDate date, LocalTime startTime, int capacity) {}

  /**
   * A booking row of a past class.
   *
   * @param slotId The class.
   * @param userId The member.
   * @param status Its status.
   * @param attendance Marked attendance, or null.
   * @param lateCancel Cancelled late.
   */
  record BookingFact(
      Long slotId, Long userId, BookingStatus status, Attendance attendance, boolean lateCancel) {

    boolean present() {
      return status == BookingStatus.BOOKED && attendance != Attendance.ABSENT;
    }

    boolean absent() {
      return status == BookingStatus.BOOKED && attendance == Attendance.ABSENT;
    }

    boolean late() {
      return status == BookingStatus.CANCELLED && lateCancel;
    }
  }

  /**
   * Figures of some classes.
   *
   * @param classes The classes.
   * @param bookings Booking rows (only those of these classes count).
   * @return Their figures.
   */
  static AttendanceFigures figures(
      Collection<ClassFact> classes, Collection<BookingFact> bookings) {
    Set<Long> ids = classes.stream().map(ClassFact::slotId).collect(Collectors.toSet());
    int places = classes.stream().mapToInt(ClassFact::capacity).sum();
    int present = 0;
    int absent = 0;
    int late = 0;
    int unserved = 0;
    for (BookingFact booking : bookings) {
      if (!ids.contains(booking.slotId())) {
        continue;
      }
      if (booking.present()) {
        present++;
      } else if (booking.absent()) {
        absent++;
      } else if (booking.late()) {
        late++;
      } else if (booking.status() == BookingStatus.EXPIRED) {
        unserved++;
      }
    }
    int booked = present + absent;
    return new AttendanceFigures(
        classes.size(),
        places,
        booked,
        present,
        absent,
        late,
        unserved,
        places == 0 ? null : (double) booked / places,
        booked == 0 ? null : (double) present / booked);
  }
}
