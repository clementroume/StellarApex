package apex.stellar.rigel.service;

import apex.stellar.rigel.exception.BookingRefusedException;
import apex.stellar.rigel.repository.BookingRepository;
import java.time.LocalDate;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Missed classes of the members (D293): whether a member is blocked from booking for themselves,
 * computed from their absences and late cancellations in the box's sliding window.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StrikeService {

  private final BookingRepository bookingRepository;

  /**
   * @param gymId The box.
   * @param userId The member.
   * @param settings The box's rules.
   * @param today Today in the box's zone.
   * @return The first day they book again, or null when not blocked.
   */
  public LocalDate blockedUntil(
      Long gymId, Long userId, BookingSettings settings, LocalDate today) {
    if (settings.noShowLimit() == null) {
      return null;
    }
    LocalDate from = PenaltyRules.windowStart(today, settings.noShowPeriodDays());
    return PenaltyRules.blockedUntil(
        bookingRepository.findStrikeDays(gymId, userId, from),
        settings.noShowLimit(),
        settings.noShowPeriodDays(),
        today);
  }

  /**
   * Refuses a member blocked by their missed classes (409 {@code BOOKING_BLOCKED}, with {@code
   * blockedUntil}).
   *
   * @param gymId The box.
   * @param userId The member.
   * @param settings The box's rules.
   * @param today Today in the box's zone.
   */
  public void requireNotBlocked(
      Long gymId, Long userId, BookingSettings settings, LocalDate today) {
    LocalDate until = blockedUntil(gymId, userId, settings, today);
    if (until != null) {
      throw new BookingRefusedException(
          "BOOKING_BLOCKED", "error.booking.blocked", Map.of("blockedUntil", until));
    }
  }
}
