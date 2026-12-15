package apex.stellar.rigel.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class WaitlistRulesTest {

  private static final Instant START = Instant.parse("2026-12-20T17:00:00Z");

  @Test
  void promotionEndsTheMarginBeforeTheDeadline() {
    assertThat(WaitlistRules.promotionEnd(START, 0, 30)).isEqualTo(START.minusSeconds(30 * 60));
    assertThat(WaitlistRules.promotionEnd(START, 120, 30)).isEqualTo(START.minusSeconds(150 * 60));
    assertThat(WaitlistRules.promotionEnd(START, 120, 0)).isEqualTo(START.minusSeconds(120 * 60));
  }

  @Test
  void promotesBeforeItsEndOnly() {
    Instant end = WaitlistRules.promotionEnd(START, 120, 30);
    assertThat(WaitlistRules.promotes(end.minusSeconds(1), START, 120, 30)).isTrue();
    assertThat(WaitlistRules.promotes(end, START, 120, 30)).isFalse();
  }

  @Test
  void aFreedPlaceIsHeldOnlyWhileFlaggedSomeoneElseWaitsAndThePromotionRuns() {
    Instant start = Instant.parse("2026-12-20T18:00:00Z");
    Instant now = start.minus(Duration.ofHours(5));
    Instant due = now.minusSeconds(30);
    assertThat(WaitlistRules.placeHeld(due, true, now, start, 120, 30)).isTrue();
    assertThat(WaitlistRules.placeHeld(null, true, now, start, 120, 30)).isFalse();
    assertThat(WaitlistRules.placeHeld(due, false, now, start, 120, 30)).isFalse();
    // Past the end of the promotion (2 h 30 before the start), the place is anyone's
    assertThat(WaitlistRules.placeHeld(due, true, start.minus(Duration.ofHours(2)), start, 120, 30))
        .isFalse();
  }
}
