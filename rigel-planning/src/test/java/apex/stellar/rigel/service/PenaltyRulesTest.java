package apex.stellar.rigel.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class PenaltyRulesTest {

  private static final LocalDate TODAY = LocalDate.parse("2026-12-14");

  @Test
  void offWithoutLimit() {
    assertThat(PenaltyRules.blockedUntil(List.of(TODAY, TODAY, TODAY), null, 30, TODAY)).isNull();
  }

  @Test
  void blockedWhileTheLimitIsReachedInTheWindow() {
    List<LocalDate> strikes =
        List.of(TODAY.minusDays(2), TODAY.minusDays(10), TODAY.minusDays(20), TODAY.minusDays(40));
    // Three in the window: the third most recent (20 days ago) leaves it in 10 days.
    assertThat(PenaltyRules.blockedUntil(strikes, 3, 30, TODAY)).isEqualTo(TODAY.plusDays(10));
    assertThat(PenaltyRules.blockedUntil(strikes, 4, 30, TODAY)).isNull();
    // The day it ends, the strike of 20 days ago is out of the window.
    assertThat(PenaltyRules.blockedUntil(strikes, 3, 30, TODAY.plusDays(10))).isNull();
    assertThat(PenaltyRules.blockedUntil(strikes, 3, 30, TODAY.plusDays(9))).isNotNull();
  }

  @Test
  void windowCountsTodayAndThePeriodBefore() {
    assertThat(PenaltyRules.windowStart(TODAY, 30)).isEqualTo(TODAY.minusDays(29));
    assertThat(PenaltyRules.blockedUntil(List.of(TODAY.minusDays(29)), 1, 30, TODAY))
        .isEqualTo(TODAY.plusDays(1));
    assertThat(PenaltyRules.blockedUntil(List.of(TODAY.minusDays(30)), 1, 30, TODAY)).isNull();
  }

  @Test
  void aLateCancellationOfAComingClassCountsAtOnce() {
    // Deadline of up to 24 h: the class may be tomorrow; the block lasts the period after its day.
    assertThat(PenaltyRules.blockedUntil(List.of(TODAY.plusDays(1)), 1, 30, TODAY))
        .isEqualTo(TODAY.plusDays(31));
  }
}
