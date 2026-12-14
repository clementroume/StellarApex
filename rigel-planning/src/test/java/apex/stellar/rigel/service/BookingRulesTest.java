package apex.stellar.rigel.service;

import static org.assertj.core.api.Assertions.assertThat;

import apex.stellar.rigel.model.enums.SlotStatus;
import apex.stellar.rigel.service.BookingRules.Refusal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class BookingRulesTest {

  private static final Instant START = Instant.parse("2026-12-20T17:00:00Z");
  private static final LocalDate DAY = LocalDate.parse("2026-12-20");

  private static Refusal check(SlotStatus status, Instant now, LocalDate today, long booked) {
    return BookingRules.checkSelf(status, START, DAY, now, today, 14, booked, 10);
  }

  @Test
  void allowedWithinTheWindowWithAFreePlace() {
    assertThat(check(SlotStatus.SCHEDULED, START.minusSeconds(60), DAY, 9)).isNull();
    assertThat(check(SlotStatus.SCHEDULED, START.minusSeconds(86400 * 14), DAY.minusDays(14), 0))
        .isNull();
  }

  @Test
  void refusals() {
    assertThat(check(SlotStatus.CANCELLED, START.minusSeconds(60), DAY, 0))
        .isEqualTo(Refusal.CANCELLED);
    assertThat(check(SlotStatus.SCHEDULED, START, DAY, 0)).isEqualTo(Refusal.STARTED);
    assertThat(check(SlotStatus.SCHEDULED, START.minusSeconds(86400 * 15), DAY.minusDays(15), 0))
        .isEqualTo(Refusal.NOT_OPEN);
    assertThat(check(SlotStatus.SCHEDULED, START.minusSeconds(60), DAY, 10))
        .isEqualTo(Refusal.FULL);
  }

  @Test
  void cancellationDeadline() {
    assertThat(BookingRules.cancellationDeadline(START, 0)).isNull();
    assertThat(BookingRules.cancellationDeadline(START, 120)).isEqualTo(START.minusSeconds(7200));
    assertThat(BookingRules.isLateCancel(START.minusSeconds(7201), START, 120)).isFalse();
    assertThat(BookingRules.isLateCancel(START.minusSeconds(7200), START, 120)).isTrue();
    assertThat(BookingRules.isLateCancel(START.minusSeconds(1), START, 0)).isFalse();
  }

  @Test
  void bookingOpensAtMidnightOfTheBox() {
    // Paris is UTC+1 in December: the day opens at 23:00 UTC the day before.
    assertThat(BookingRules.opensAt(DAY, java.time.ZoneId.of("Europe/Paris")))
        .isEqualTo(Instant.parse("2026-12-19T23:00:00Z"));
  }
}
