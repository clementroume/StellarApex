package apex.stellar.rigel.service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure rules of the recurring week (D262, D267): days a row gives a class on, and the instant of a
 * local time in the box's zone.
 */
public final class Recurrence {

  private Recurrence() {}

  /**
   * The instant of a local day and time in a zone. A local time skipped by a daylight-saving change
   * (2:30 on the spring change) moves forward; an ambiguous one (autumn) takes the first occurrence.
   *
   * @param date Local day.
   * @param time Local time.
   * @param zone Zone of the box.
   * @return The instant.
   */
  public static Instant instantOf(LocalDate date, LocalTime time, ZoneId zone) {
    return ZonedDateTime.of(date, time, zone).toInstant();
  }

  /**
   * Days a recurring row gives a class on, within a period.
   *
   * @param dayOfWeek ISO day of week (1 = Monday).
   * @param validFrom First valid day.
   * @param validUntil Last valid day, or null.
   * @param from First day of the period.
   * @param to Last day of the period.
   * @return The days, in order.
   */
  public static List<LocalDate> days(
      int dayOfWeek, LocalDate validFrom, LocalDate validUntil, LocalDate from, LocalDate to) {
    LocalDate start = from.isAfter(validFrom) ? from : validFrom;
    LocalDate end = validUntil != null && validUntil.isBefore(to) ? validUntil : to;
    List<LocalDate> days = new ArrayList<>();
    for (LocalDate day = start.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(dayOfWeek)));
        !day.isAfter(end);
        day = day.plusWeeks(1)) {
      days.add(day);
    }
    return days;
  }

  /**
   * Last day classes are written for (D262): the booking window plus a margin.
   *
   * @param today Today in the box's zone.
   * @param bookingWindowDays Booking window of the box.
   * @param marginDays Days beyond the window.
   * @return The last day.
   */
  public static LocalDate horizonEnd(LocalDate today, int bookingWindowDays, int marginDays) {
    return today.plusDays((long) bookingWindowDays + marginDays);
  }
}
