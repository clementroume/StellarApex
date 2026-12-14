package apex.stellar.rigel.service;

import apex.stellar.rigel.model.enums.PlanKind;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Set;

/**
 * Rules of the plans (D294): the period a class counts in and whether a member's plan lets them
 * book it for themselves. Pure: no Spring, no database.
 */
public final class PlanRules {

  /** Last day of a plan without end, for the queries. */
  public static final LocalDate NO_END = LocalDate.of(9999, 12, 31);

  /** Why a plan refuses a class. */
  public enum Refusal {
    /** No plan holds on the class's day and the box requires one. */
    NO_PLAN,
    /** The plan does not open the class's track. */
    TRACK_NOT_IN_PLAN,
    /** The classes of the period are all taken. */
    QUOTA_REACHED;

    /**
     * @return The ProblemDetail code.
     */
    public String code() {
      return name();
    }
  }

  /**
   * Days counted together.
   *
   * @param from First day.
   * @param to Last day.
   */
  public record Period(LocalDate from, LocalDate to) {}

  private PlanRules() {}

  /**
   * The period a class counts in: its week (Monday to Sunday) or calendar month, or the whole plan
   * for a pack, always within the days of the plan.
   *
   * @param kind The plan's kind.
   * @param classDay Local day of the class.
   * @param validFrom First day of the plan.
   * @param validUntil Last day of the plan, or null.
   * @return The period, or null for an unlimited plan.
   */
  public static Period period(
      PlanKind kind, LocalDate classDay, LocalDate validFrom, LocalDate validUntil) {
    LocalDate from;
    LocalDate to;
    switch (kind) {
      case UNLIMITED -> {
        return null;
      }
      case WEEKLY -> {
        from = classDay.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        to = from.plusDays(6);
      }
      case MONTHLY -> {
        from = classDay.withDayOfMonth(1);
        to = classDay.with(TemporalAdjusters.lastDayOfMonth());
      }
      default -> {
        from = validFrom;
        to = validUntil == null ? NO_END : validUntil;
      }
    }
    LocalDate end = validUntil == null ? NO_END : validUntil;
    return new Period(from.isBefore(validFrom) ? validFrom : from, to.isAfter(end) ? end : to);
  }

  /**
   * Whether a member may book a class for themselves under their plan.
   *
   * @param plansRequired Whether the box requires a plan.
   * @param exempt Staff of the box: no plan needed (they coach it).
   * @param kind Kind of the member's plan on the class's day, or null when none.
   * @param maxBookings Classes of the period, null for unlimited.
   * @param trackIds Tracks the plan opens (empty = all).
   * @param trackId The class's track.
   * @param used Classes already booked in the class's period.
   * @return The refusal, or null.
   */
  public static Refusal check(
      boolean plansRequired,
      boolean exempt,
      PlanKind kind,
      Integer maxBookings,
      Set<Long> trackIds,
      Long trackId,
      long used) {
    if (kind == null) {
      return plansRequired && !exempt ? Refusal.NO_PLAN : null;
    }
    if (!trackIds.isEmpty() && !trackIds.contains(trackId)) {
      return Refusal.TRACK_NOT_IN_PLAN;
    }
    if (kind != PlanKind.UNLIMITED && maxBookings != null && used >= maxBookings) {
      return Refusal.QUOTA_REACHED;
    }
    return null;
  }
}
