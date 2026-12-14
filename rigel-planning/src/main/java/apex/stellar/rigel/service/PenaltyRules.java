package apex.stellar.rigel.service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * Pure rules of missed classes (D293): an absence marked by staff or a late cancellation, not
 * excused, counts on the local day of its class. A member reaching the box's limit within its
 * sliding window no longer books for themselves until enough of them leave the window. Computed,
 * never stored: a corrected attendance or an excuse takes effect at once.
 */
public final class PenaltyRules {

  private PenaltyRules() {}

  /**
   * First local day still counted in the window ending today.
   *
   * @param today Today in the box's zone.
   * @param periodDays Length of the window.
   * @return The first day of the window.
   */
  public static LocalDate windowStart(LocalDate today, int periodDays) {
    return today.minusDays(periodDays - 1L);
  }

  /**
   * Until when a member is blocked.
   *
   * @param strikeDays Local days of their missed classes (any order, may reach outside the window; a
   *     late cancellation of a coming class counts from the cancellation, dated by its class).
   * @param limit Missed classes that block, or null when the box blocks nobody.
   * @param periodDays Length of the sliding window, in days.
   * @param today Today in the box's zone.
   * @return The first day they book again, or null when not blocked.
   */
  public static LocalDate blockedUntil(
      List<LocalDate> strikeDays, Integer limit, int periodDays, LocalDate today) {
    if (limit == null) {
      return null;
    }
    LocalDate start = windowStart(today, periodDays);
    List<LocalDate> counted =
        strikeDays.stream()
            .filter(d -> !d.isBefore(start))
            .sorted(Comparator.reverseOrder())
            .toList();
    if (counted.size() < limit) {
      return null;
    }
    // The count drops under the limit once the limit-th most recent one leaves the window.
    return counted.get(limit - 1).plusDays(periodDays);
  }
}
