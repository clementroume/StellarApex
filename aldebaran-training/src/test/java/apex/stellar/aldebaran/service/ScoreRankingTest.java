package apex.stellar.aldebaran.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import apex.stellar.aldebaran.model.entities.Score;
import apex.stellar.aldebaran.model.entities.Score.ScalingLevel;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

class ScoreRankingTest {

  private static Score time(long id, ScalingLevel scaling, Integer seconds, Integer capReps) {
    return Score.builder()
        .id(id)
        .scaling(scaling)
        .timeSeconds(seconds)
        .timeCapped(capReps != null)
        .reps(capReps)
        .build();
  }

  @Test
  @DisplayName("bestFirst: tier, then finished times, then capped scores by reps")
  void bestFirst_Time() {
    Score scaledFast = time(1, ScalingLevel.SCALED, 100, null);
    Score rxCapped = time(2, ScalingLevel.RX, null, 80);
    Score rxCappedMore = time(3, ScalingLevel.RX, null, 90);
    Score rxSlow = time(4, ScalingLevel.RX, 900, null);
    Score officialSlow = time(5, ScalingLevel.SCALED, 1000, null);
    officialSlow.setScaledOfficial(true);

    List<Score> sorted =
        List.of(scaledFast, rxCapped, rxCappedMore, rxSlow, officialSlow).stream()
            .sorted(ScoreRanking.bestFirst(ScoreType.TIME))
            .toList();

    // RX, then the official Scaled version, then any other Scaled (D141)
    assertEquals(List.of(rxSlow, rxCappedMore, rxCapped, officialSlow, scaledFast), sorted);
  }

  @Test
  @DisplayName("bestFirst / leaderboardSort: the longest time wins on a max hold (higherIsBetter, lot E 7.2)")
  void longerWins_Time() {
    Score shortHold = time(1, ScalingLevel.RX, 45, null);
    Score longHold = time(2, ScalingLevel.RX, 90, null);

    assertEquals(
        List.of(longHold, shortHold),
        List.of(shortHold, longHold).stream().sorted(ScoreRanking.bestFirst(ScoreType.TIME, true)).toList());
    assertEquals(
        List.of(longHold, shortHold),
        List.of(shortHold, longHold).stream()
            .sorted(ScoreRanking.rankingFirst(ScoreType.TIME, true))
            .toList());
    assertEquals(
        Sort.Order.desc("timeSeconds").nullsLast(),
        ScoreRanking.leaderboardSort(ScoreType.TIME, true).getOrderFor("timeSeconds"));
  }

  @Test
  @DisplayName("performanceBestFirst: missing values rank last")
  void performance_NullsLast() {
    Score none = Score.builder().id(1L).scaling(ScalingLevel.RX).build();
    Score heavy = Score.builder().id(2L).scaling(ScalingLevel.RX).maxWeightKg(120.0).build();

    List<Score> sorted =
        List.of(none, heavy).stream()
            .sorted(ScoreRanking.performanceBestFirst(ScoreType.WEIGHT))
            .toList();

    assertEquals(List.of(heavy, none), sorted);
  }

  @Test
  @DisplayName("leaderboardSort: TIME puts finished first, then capped by reps, ties by log time")
  void leaderboardSort_Time() {
    Sort sort = ScoreRanking.leaderboardSort(ScoreType.TIME);

    assertEquals(
        Sort.by(
            Sort.Order.asc("timeCapped"),
            Sort.Order.asc("timeSeconds").nullsLast(),
            Sort.Order.desc("reps").nullsLast(),
            Sort.Order.asc("tiebreakSeconds").nullsLast(),
            Sort.Order.asc("loggedAt"),
            Sort.Order.asc("id")),
        sort);
  }

  @Test
  @DisplayName("rankingFirst: equal performances ranked by tiebreak, scores without one last")
  void rankingFirst_Tiebreak() {
    Score slowTb = time(1, ScalingLevel.RX, null, 150);
    slowTb.setTiebreakSeconds(700);
    Score fastTb = time(2, ScalingLevel.RX, null, 150);
    fastTb.setTiebreakSeconds(650);
    Score noTb = time(3, ScalingLevel.RX, null, 150);
    Score moreReps = time(4, ScalingLevel.RX, null, 151);

    List<Score> sorted =
        List.of(slowTb, noTb, fastTb, moreReps).stream()
            .sorted(ScoreRanking.rankingFirst(ScoreType.TIME))
            .toList();

    assertEquals(List.of(moreReps, fastTb, slowTb, noTb), sorted);
  }

  @Test
  @DisplayName("bestFirst: ROUNDS ranks by rounds, a personal record ignores the tiebreak")
  void bestFirst_RoundsIgnoresTiebreak() {
    Score fewer = Score.builder().id(1L).scaling(ScalingLevel.RX).rounds(18).tiebreakSeconds(5).build();
    Score more = Score.builder().id(2L).scaling(ScalingLevel.RX).rounds(24).build();

    assertEquals(
        List.of(more, fewer),
        List.of(fewer, more).stream().sorted(ScoreRanking.bestFirst(ScoreType.ROUNDS)).toList());
  }
}
