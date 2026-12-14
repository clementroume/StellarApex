package apex.stellar.rigel.service;

import apex.stellar.rigel.model.entities.GymPlanningSettings;

/**
 * The booking rules of a box (defaults for a box without settings).
 *
 * @param bookingWindowDays Days before a class its members book it.
 * @param cancellationDeadlineMinutes Minutes before a class a cancellation becomes late (0 = none).
 * @param promotionMarginMinutes The waitlist stops this many minutes before the deadline.
 * @param noShowLimit Missed classes that block self-booking, or null when off.
 * @param noShowPeriodDays Sliding window of the missed classes, in days.
 * @param plansRequired Whether a member needs a plan to book for themselves (D294).
 */
public record BookingSettings(
    int bookingWindowDays,
    int cancellationDeadlineMinutes,
    int promotionMarginMinutes,
    Integer noShowLimit,
    int noShowPeriodDays,
    boolean plansRequired) {

  /** Settings of a box that saved none. */
  public static final BookingSettings DEFAULTS =
      new BookingSettings(
          GymPlanningSettings.DEFAULT_BOOKING_WINDOW_DAYS,
          0,
          GymPlanningSettings.DEFAULT_PROMOTION_MARGIN_MINUTES,
          null,
          GymPlanningSettings.DEFAULT_NO_SHOW_PERIOD_DAYS,
          false);

  /**
   * @param settings A box's row.
   * @return Its rules.
   */
  public static BookingSettings of(GymPlanningSettings settings) {
    return new BookingSettings(
        settings.getBookingWindowDays(),
        settings.getCancellationDeadlineMinutes(),
        settings.getPromotionMarginMinutes(),
        settings.getNoShowLimit(),
        settings.getNoShowPeriodDays(),
        settings.isPlansRequired());
  }
}
