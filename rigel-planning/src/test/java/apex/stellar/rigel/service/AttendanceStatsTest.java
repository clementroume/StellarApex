package apex.stellar.rigel.service;

import static org.assertj.core.api.Assertions.assertThat;

import apex.stellar.rigel.dto.AttendanceFigures;
import apex.stellar.rigel.model.enums.Attendance;
import apex.stellar.rigel.model.enums.BookingStatus;
import apex.stellar.rigel.service.AttendanceStats.BookingFact;
import apex.stellar.rigel.service.AttendanceStats.ClassFact;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class AttendanceStatsTest {

  private static final LocalDate DAY = LocalDate.of(2026, 12, 8);

  @Test
  void plannedAgainstDone() {
    List<ClassFact> classes =
        List.of(
            new ClassFact(1L, 7L, DAY, LocalTime.of(7, 0), 10),
            new ClassFact(2L, 7L, DAY, LocalTime.of(18, 0), 10));
    List<BookingFact> bookings =
        List.of(
            new BookingFact(1L, 1L, BookingStatus.BOOKED, null, false),
            new BookingFact(1L, 2L, BookingStatus.BOOKED, Attendance.PRESENT, false),
            new BookingFact(1L, 3L, BookingStatus.BOOKED, Attendance.ABSENT, false),
            new BookingFact(2L, 4L, BookingStatus.CANCELLED, null, true),
            new BookingFact(2L, 5L, BookingStatus.CANCELLED, null, false),
            new BookingFact(2L, 6L, BookingStatus.EXPIRED, null, false),
            new BookingFact(9L, 1L, BookingStatus.BOOKED, null, false));

    AttendanceFigures figures = AttendanceStats.figures(classes, bookings);

    assertThat(figures.classes()).isEqualTo(2);
    assertThat(figures.places()).isEqualTo(20);
    assertThat(figures.booked()).isEqualTo(3);
    assertThat(figures.present()).isEqualTo(2);
    assertThat(figures.absent()).isEqualTo(1);
    assertThat(figures.lateCancels()).isEqualTo(1);
    assertThat(figures.unserved()).isEqualTo(1);
    assertThat(figures.fillRate()).isEqualTo(0.15);
    assertThat(figures.presenceRate()).isEqualTo(2.0 / 3);
  }

  @Test
  void noClassNoRate() {
    AttendanceFigures figures = AttendanceStats.figures(List.of(), List.of());

    assertThat(figures.fillRate()).isNull();
    assertThat(figures.presenceRate()).isNull();
  }
}
