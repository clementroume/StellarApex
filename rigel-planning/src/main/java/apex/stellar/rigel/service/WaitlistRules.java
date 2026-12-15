package apex.stellar.rigel.service;

import java.time.Duration;
import java.time.Instant;

/**
 * Pure rules of the waitlist (D292): a freed place goes to the first eligible member waiting
 * until the promotion ends, a margin before the cancellation deadline, so a member given a place
 * without acting always keeps that margin to cancel without it counting.
 */
public final class WaitlistRules {

  private WaitlistRules() {}

  /**
   * Instant the waitlist stops giving places.
   *
   * @param startsAt Start of the class.
   * @param cancellationDeadlineMinutes The box's cancellation deadline (0 = none).
   * @param promotionMarginMinutes The box's promotion margin.
   * @return The end of the automatic promotion.
   */
  public static Instant promotionEnd(
      Instant startsAt, int cancellationDeadlineMinutes, int promotionMarginMinutes) {
    return startsAt.minus(
        Duration.ofMinutes((long) cancellationDeadlineMinutes + promotionMarginMinutes));
  }

  /**
   * @param now Current instant.
   * @param startsAt Start of the class.
   * @param cancellationDeadlineMinutes The box's cancellation deadline.
   * @param promotionMarginMinutes The box's promotion margin.
   * @return Whether a freed place still goes to the waitlist.
   */
  public static boolean promotes(
      Instant now, Instant startsAt, int cancellationDeadlineMinutes, int promotionMarginMinutes) {
    return now.isBefore(promotionEnd(startsAt, cancellationDeadlineMinutes, promotionMarginMinutes));
  }

  /**
   * Whether a free place is kept for the waitlist (D311): a place freed while the promotion runs
   * stays the waitlist's until a promotion pass has run, even a failed one, as long as someone
   * else waits and the promotion has not ended.
   *
   * @param promotionDueAt When a place freed and no pass ran since, or null.
   * @param othersWaiting Whether a member other than the one asking is waiting.
   * @param now Current instant.
   * @param startsAt Start of the class.
   * @param cancellationDeadlineMinutes The box's cancellation deadline.
   * @param promotionMarginMinutes The box's promotion margin.
   * @return Whether a member may not book the place for themselves.
   */
  public static boolean placeHeld(
      Instant promotionDueAt,
      boolean othersWaiting,
      Instant now,
      Instant startsAt,
      int cancellationDeadlineMinutes,
      int promotionMarginMinutes) {
    return promotionDueAt != null
        && othersWaiting
        && promotes(now, startsAt, cancellationDeadlineMinutes, promotionMarginMinutes);
  }
}
