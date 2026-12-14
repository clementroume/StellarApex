package apex.stellar.rigel.model.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Planning settings of a box; a box without a row uses the defaults. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "gym_planning_settings")
public class GymPlanningSettings {

  /** Booking window of a box without settings, in days. */
  public static final int DEFAULT_BOOKING_WINDOW_DAYS = 14;

  /** Promotion margin of a box without settings, in minutes. */
  public static final int DEFAULT_PROMOTION_MARGIN_MINUTES = 30;

  /** No-show window of a box without settings, in days. */
  public static final int DEFAULT_NO_SHOW_PERIOD_DAYS = 30;

  @Id
  @Column(name = "gym_id")
  private Long gymId;

  /** An athlete books from this many days before the class until it starts. */
  @Column(name = "booking_window_days", nullable = false)
  private int bookingWindowDays;

  /** Minutes before a class after which a member's cancellation is late (0 = none, D291). */
  @Column(name = "cancellation_deadline_minutes", nullable = false)
  private int cancellationDeadlineMinutes;

  /** The waitlist stops giving places this many minutes before the deadline (D292). */
  @Column(name = "promotion_margin_minutes", nullable = false)
  @Builder.Default
  private int promotionMarginMinutes = DEFAULT_PROMOTION_MARGIN_MINUTES;

  /** Missed classes that block self-booking, or null when off (D293). */
  @Column(name = "no_show_limit")
  private Integer noShowLimit;

  /** Sliding window, in days, of the missed classes counted (D293). */
  @Column(name = "no_show_period_days", nullable = false)
  @Builder.Default
  private int noShowPeriodDays = DEFAULT_NO_SHOW_PERIOD_DAYS;

  /** Without a plan a member cannot book for themselves (D294); false: free booking. */
  @Column(name = "plans_required", nullable = false)
  private boolean plansRequired;
}
