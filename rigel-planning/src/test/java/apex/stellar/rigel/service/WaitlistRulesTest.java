package apex.stellar.rigel.service;

import static org.assertj.core.api.Assertions.assertThat;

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
}
