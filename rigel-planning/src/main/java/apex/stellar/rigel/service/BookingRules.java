package apex.stellar.rigel.service;

import apex.stellar.rigel.model.enums.SlotStatus;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Pure rules of a member booking for themselves (D265): a scheduled class, not begun, within the
 * booking window, with a free place. Staff adding a member skip the window and the capacity.
 */
public final class BookingRules {

  private BookingRules() {}

  /** Why a member cannot book a class for themselves. */
  public enum Refusal {
    CANCELLED,
    STARTED,
    NOT_OPEN,
    FULL
  }

  /**
   * First local day a class can be booked.
   *
   * @param classDay Local day of the class.
   * @param bookingWindowDays Booking window of the box.
   * @return The day bookings open.
   */
  public static LocalDate opensOn(LocalDate classDay, int bookingWindowDays) {
    return classDay.minusDays(bookingWindowDays);
  }

  /**
   * Checks a member's own booking.
   *
   * @param status Status of the class.
   * @param startsAt Start of the class.
   * @param classDay Local day of the class.
   * @param now Current instant.
   * @param today Today in the box's zone.
   * @param bookingWindowDays Booking window of the box.
   * @param booked Places taken.
   * @param capacity Places of the class.
   * @return Why it is refused, or null when allowed.
   */
  public static Refusal checkSelf(
      SlotStatus status,
      Instant startsAt,
      LocalDate classDay,
      Instant now,
      LocalDate today,
      int bookingWindowDays,
      long booked,
      int capacity) {
    if (status != SlotStatus.SCHEDULED) {
      return Refusal.CANCELLED;
    }
    if (!now.isBefore(startsAt)) {
      return Refusal.STARTED;
    }
    if (today.isBefore(opensOn(classDay, bookingWindowDays))) {
      return Refusal.NOT_OPEN;
    }
    if (booked >= capacity) {
      return Refusal.FULL;
    }
    return null;
  }
}
