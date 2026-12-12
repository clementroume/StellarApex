package apex.stellar.aldebaran.service;

import apex.stellar.aldebaran.model.entities.Score;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import java.util.Comparator;
import java.util.Map;
import java.util.function.Function;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;

/**
 * Single ordering of scores, shared by personal records, rank comparison and leaderboards.
 *
 * <p>Best first: the level ({@code RX > official Scaled > other Scaled}, D141), then the performance for
 * the WOD's score type. For TIME, every finished time beats every time-capped score, and capped
 * scores are ranked by the reps completed at the cap. Missing values rank last.
 *
 * <p>A WOD whose rules say "the longer wins" ({@code higherIsBetter}, a max hold, lot E 7.2) ranks the
 * longest time first; every other TIME score ranks the shortest first.
 *
 * <p>The optional tiebreak time only separates equal performances between athletes (compare,
 * leaderboard); a personal record never depends on it. A WOD that follows another may then break
 * the remaining ties by the athletes' scores on that WOD ({@link #followedTiebreak}).
 */
public final class ScoreRanking {

  private ScoreRanking() {}

  /**
   * Orders scores of the same WOD, best first.
   *
   * @param type The WOD's score type.
   * @return A comparator placing the best score first.
   */
  public static Comparator<Score> bestFirst(ScoreType type) {
    return bestFirst(type, false);
  }

  /**
   * Orders scores of the same WOD, best first.
   *
   * @param type The WOD's score type.
   * @param longerWins Whether the longest time wins (WOD rule {@code higherIsBetter}, TIME only).
   * @return A comparator placing the best score first.
   */
  public static Comparator<Score> bestFirst(ScoreType type, boolean longerWins) {
    return Comparator.<Score>comparingInt(s -> -s.tier())
        .thenComparing(performanceBestFirst(type, longerWins));
  }

  /**
   * Orders scores of different athletes on the same WOD and scaling level: performance, then the
   * lower tiebreak time (scores without one after those with one).
   *
   * @param type The WOD's score type.
   * @return A comparator placing the best-ranked score first.
   */
  public static Comparator<Score> rankingFirst(ScoreType type) {
    return rankingFirst(type, false);
  }

  /**
   * Orders scores of different athletes on the same WOD and scaling level, best first.
   *
   * @param type The WOD's score type.
   * @param longerWins Whether the longest time wins (WOD rule {@code higherIsBetter}, TIME only).
   * @return A comparator placing the best-ranked score first.
   */
  public static Comparator<Score> rankingFirst(ScoreType type, boolean longerWins) {
    return performanceBestFirst(type, longerWins).thenComparing(ascending(Score::getTiebreakSeconds));
  }

  /**
   * Ties of a WOD that follows another and says so (18.2a after 18.2, M2): the athlete's ranked
   * score on the WOD followed, best first; an athlete without one comes after those with one.
   *
   * @param followedByUser Each athlete's best score on the WOD followed, by user ID.
   * @param followedType The score type of the WOD followed.
   * @param followedLongerWins Whether the longest time wins on the WOD followed.
   * @return A comparator separating equal performances.
   */
  public static Comparator<Score> followedTiebreak(
      Map<Long, Score> followedByUser, ScoreType followedType, boolean followedLongerWins) {
    Comparator<Score> followed =
        Comparator.nullsLast(rankingFirst(followedType, followedLongerWins));
    return Comparator.comparing((Score s) -> followedByUser.get(s.getUserId()), followed);
  }

  /**
   * Orders scores of the same WOD and scaling level by performance only, best first.
   *
   * @param type The WOD's score type.
   * @return A comparator placing the best performance first.
   */
  public static Comparator<Score> performanceBestFirst(ScoreType type) {
    return performanceBestFirst(type, false);
  }

  /**
   * Orders scores of the same WOD and scaling level by performance only, best first.
   *
   * @param type The WOD's score type.
   * @param longerWins Whether the longest time wins (WOD rule {@code higherIsBetter}, TIME only).
   * @return A comparator placing the best performance first.
   */
  public static Comparator<Score> performanceBestFirst(ScoreType type, boolean longerWins) {
    return switch (type) {
      case TIME ->
          Comparator.comparing((Score s) -> Boolean.TRUE.equals(s.getTimeCapped()))
              .thenComparing(
                  longerWins ? descending(Score::getTimeSeconds) : ascending(Score::getTimeSeconds))
              .thenComparing(descending(Score::getReps));
      case ROUNDS -> descending(Score::getRounds);
      case REPS -> descending(Score::getReps);
      case WEIGHT -> descending(Score::getMaxWeightKg);
      case LOAD -> descending(Score::getTotalLoadKg);
      case CALORIES -> descending(Score::getTotalCalories);
      case DISTANCE -> descending(Score::getTotalDistanceMeters);
      case NONE -> Comparator.comparing(Score::getDate, Comparator.reverseOrder());
    };
  }

  /**
   * Database sort matching {@link #rankingFirst(ScoreType)}, for paginated leaderboards.
   *
   * @param type The WOD's score type.
   * @return The sort to apply to a scores query.
   */
  public static Sort leaderboardSort(ScoreType type) {
    return leaderboardSort(type, false);
  }

  /**
   * Database sort matching {@link #rankingFirst(ScoreType, boolean)}, for paginated leaderboards.
   *
   * @param type The WOD's score type.
   * @param longerWins Whether the longest time wins (WOD rule {@code higherIsBetter}, TIME only).
   * @return The sort to apply to a scores query.
   */
  public static Sort leaderboardSort(ScoreType type, boolean longerWins) {
    Sort performance =
        switch (type) {
          case TIME ->
              Sort.by(
                  Order.asc("timeCapped"),
                  longerWins
                      ? Order.desc("timeSeconds").nullsLast()
                      : Order.asc("timeSeconds").nullsLast(),
                  Order.desc("reps").nullsLast());
          case ROUNDS -> Sort.by(Order.desc("rounds").nullsLast());
          case REPS -> Sort.by(Order.desc("reps").nullsLast());
          case WEIGHT -> Sort.by(Order.desc("maxWeightKg").nullsLast());
          case LOAD -> Sort.by(Order.desc("totalLoadKg").nullsLast());
          case CALORIES -> Sort.by(Order.desc("totalCalories").nullsLast());
          case DISTANCE -> Sort.by(Order.desc("totalDistanceMeters").nullsLast());
          case NONE -> Sort.by(Order.desc("date"));
        };
    // Ties: the optional tiebreak time, then the earliest logged score, then a stable order
    return performance.and(
        Sort.by(Order.asc("tiebreakSeconds").nullsLast(), Order.asc("loggedAt"), Order.asc("id")));
  }

  private static <T extends Comparable<? super T>> Comparator<Score> ascending(
      Function<Score, T> value) {
    return Comparator.comparing(value, Comparator.nullsLast(Comparator.naturalOrder()));
  }

  private static <T extends Comparable<? super T>> Comparator<Score> descending(
      Function<Score, T> value) {
    return Comparator.comparing(value, Comparator.nullsLast(Comparator.reverseOrder()));
  }
}
