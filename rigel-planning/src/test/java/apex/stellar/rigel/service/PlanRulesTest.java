package apex.stellar.rigel.service;

import static org.assertj.core.api.Assertions.assertThat;

import apex.stellar.rigel.model.enums.PlanKind;
import apex.stellar.rigel.service.PlanRules.Period;
import apex.stellar.rigel.service.PlanRules.Refusal;
import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PlanRulesTest {

  // A Wednesday
  private static final LocalDate DAY = LocalDate.of(2026, 12, 16);

  @Test
  void aClassCountsInItsWeekItsMonthOrTheWholePack() {
    LocalDate from = LocalDate.of(2026, 1, 1);
    assertThat(PlanRules.period(PlanKind.UNLIMITED, DAY, from, null)).isNull();
    assertThat(PlanRules.period(PlanKind.WEEKLY, DAY, from, null))
        .isEqualTo(new Period(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 20)));
    assertThat(PlanRules.period(PlanKind.MONTHLY, DAY, from, null))
        .isEqualTo(new Period(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)));
    assertThat(PlanRules.period(PlanKind.PACK, DAY, from, LocalDate.of(2027, 3, 31)))
        .isEqualTo(new Period(from, LocalDate.of(2027, 3, 31)));
  }

  @Test
  void thePeriodStaysWithinTheDaysOfThePlan() {
    // Given on Wednesday until Saturday: the classes of Monday and Sunday count elsewhere
    assertThat(PlanRules.period(PlanKind.WEEKLY, DAY, DAY, DAY.plusDays(3)))
        .isEqualTo(new Period(DAY, DAY.plusDays(3)));
    assertThat(PlanRules.period(PlanKind.MONTHLY, DAY, DAY.minusDays(3), null))
        .isEqualTo(new Period(DAY.minusDays(3), LocalDate.of(2026, 12, 31)));
  }

  @Test
  void withoutAPlanOnlyABoxRequiringOneRefusesAndNeverItsStaff() {
    assertThat(PlanRules.check(false, false, null, null, Set.of(), 1L, 0)).isNull();
    assertThat(PlanRules.check(true, false, null, null, Set.of(), 1L, 0))
        .isEqualTo(Refusal.NO_PLAN);
    assertThat(PlanRules.check(true, true, null, null, Set.of(), 1L, 0)).isNull();
  }

  @Test
  void aPlanRefusesATrackItDoesNotOpenAndAPeriodUsedUp() {
    assertThat(PlanRules.check(false, false, PlanKind.WEEKLY, 3, Set.of(2L), 1L, 0))
        .isEqualTo(Refusal.TRACK_NOT_IN_PLAN);
    assertThat(PlanRules.check(false, false, PlanKind.WEEKLY, 3, Set.of(1L, 2L), 1L, 2)).isNull();
    assertThat(PlanRules.check(false, false, PlanKind.WEEKLY, 3, Set.of(), 1L, 3))
        .isEqualTo(Refusal.QUOTA_REACHED);
    assertThat(PlanRules.check(true, false, PlanKind.UNLIMITED, null, Set.of(), 1L, 99)).isNull();
  }
}
