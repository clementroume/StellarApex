package apex.stellar.rigel.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class RecurrenceTest {

  private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

  @Test
  void daysFollowTheDayOfWeekWithinBothRanges() {
    // Tuesdays (2) valid from Wed 2026-12-02 to Tue 2026-12-22, period Dec 1 - Dec 31
    assertThat(
            Recurrence.days(
                2,
                LocalDate.parse("2026-12-02"),
                LocalDate.parse("2026-12-22"),
                LocalDate.parse("2026-12-01"),
                LocalDate.parse("2026-12-31")))
        .containsExactly(
            LocalDate.parse("2026-12-08"),
            LocalDate.parse("2026-12-15"),
            LocalDate.parse("2026-12-22"));
  }

  @Test
  void openEndedRowStopsAtThePeriod() {
    assertThat(
            Recurrence.days(
                1, LocalDate.parse("2026-01-01"), null,
                LocalDate.parse("2026-12-14"), LocalDate.parse("2026-12-21")))
        .containsExactly(LocalDate.parse("2026-12-14"), LocalDate.parse("2026-12-21"));
  }

  @Test
  void closedBeforeThePeriodGivesNothing() {
    assertThat(
            Recurrence.days(
                1, LocalDate.parse("2026-01-01"), LocalDate.parse("2026-06-01"),
                LocalDate.parse("2026-12-14"), LocalDate.parse("2026-12-21")))
        .isEmpty();
  }

  @Test
  void localTimeSkippedBySpringChangeMovesForward() {
    // 2027-03-28: Paris goes from 02:00 to 03:00
    assertThat(Recurrence.instantOf(LocalDate.parse("2027-03-28"), LocalTime.of(2, 30), PARIS))
        .isEqualTo(Instant.parse("2027-03-28T01:30:00Z"));
  }

  @Test
  void ambiguousAutumnTimeTakesTheFirstOccurrence() {
    // 2026-10-25: Paris goes back from 03:00 to 02:00; 02:30 happens twice
    assertThat(Recurrence.instantOf(LocalDate.parse("2026-10-25"), LocalTime.of(2, 30), PARIS))
        .isEqualTo(Instant.parse("2026-10-25T00:30:00Z"));
  }

  @Test
  void horizonIsTheWindowPlusTheMargin() {
    assertThat(Recurrence.horizonEnd(LocalDate.parse("2026-12-14"), 14, 7))
        .isEqualTo(LocalDate.parse("2027-01-04"));
  }
}
