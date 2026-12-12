package apex.stellar.aldebaran.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import apex.stellar.aldebaran.exception.InvalidWodException;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.WodBlock;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.entities.WodTeamGroup;
import apex.stellar.aldebaran.model.enums.PerformedBy;
import apex.stellar.aldebaran.model.enums.RelayHandover;
import apex.stellar.aldebaran.model.enums.ScoreMode;
import apex.stellar.aldebaran.model.enums.TeamScoreMode;
import apex.stellar.aldebaran.model.enums.Unit;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WodModelRulesTest {

  private static Wod wod(ScoreType scoreType, Integer teamSize, int lines) {
    List<WodMovement> movements = new ArrayList<>();
    for (int i = 1; i <= lines; i++) {
      WodMovement line = new WodMovement();
      line.setOrderIndex(i);
      movements.add(line);
    }
    return Wod.builder().scoreType(scoreType).teamSize(teamSize).movements(movements).build();
  }

  private static WodBlock block(int index) {
    return WodBlock.builder().blockIndex(index).build();
  }

  private static WodTeamGroup group(int index, int size, Integer men, Integer women) {
    return WodTeamGroup.builder().groupIndex(index).size(size).men(men).women(women).build();
  }

  private static void assertRefused(Wod wod, String key) {
    assertThatThrownBy(() -> WodModelRules.normalizeAndCheck(wod))
        .isInstanceOf(InvalidWodException.class)
        .extracting("messageKey")
        .isEqualTo(key);
  }

  @Test
  @DisplayName("AMRAP rounds: men's and women's reps per round from the lines, none when irregular (lot E 4.7)")
  void roundReps() {
    Wod amrap = wod(ScoreType.REPS, null, 2);
    amrap.setWodType(Wod.WodType.AMRAP);
    amrap.setStructure(Wod.WodStructure.ROUNDS);
    amrap.setRepsPerRound(999);
    WodMovement row = amrap.getMovements().get(0);
    row.setCalories(15);
    row.setCaloriesFemale(12);
    amrap.getMovements().get(1).setRepsScheme("10");
    WodModelRules.normalizeAndCheck(amrap);
    assertThat(amrap.getRepsPerRound()).isEqualTo(25);
    assertThat(amrap.getRules().getRepsPerRoundFemale()).isEqualTo(22);

    // Women's reps on a line
    amrap.getMovements().get(1).getRules().setRepsSchemeFemale("8");
    WodModelRules.normalizeAndCheck(amrap);
    assertThat(amrap.getRules().getRepsPerRoundFemale()).isEqualTo(20);

    // Reps added along the rounds: rounds are no longer equal
    amrap.getMovements().get(1).getRules().setRepsIncrement(2);
    WodModelRules.normalizeAndCheck(amrap);
    assertThat(amrap.getRepsPerRound()).isNull();
    assertThat(amrap.getRules().getRepsPerRoundFemale()).isNull();

    // A distance in the round: counted as the WOD says (Open 24.2: a meter rowed is a rep), kept as written
    Wod open = wod(ScoreType.REPS, null, 2);
    open.setWodType(Wod.WodType.AMRAP);
    open.setStructure(Wod.WodStructure.ROUNDS);
    open.getMovements().get(0).setDistance(300.0);
    open.getMovements().get(1).setRepsScheme("10");
    open.setRepsPerRound(310);
    WodModelRules.normalizeAndCheck(open);
    assertThat(open.getRepsPerRound()).isEqualTo(310);

    // Another format never has one
    Wod forTime = wod(ScoreType.TIME, null, 1);
    forTime.getMovements().get(0).setRepsScheme("10");
    forTime.setRepsPerRound(10);
    WodModelRules.normalizeAndCheck(forTime);
    assertThat(forTime.getRepsPerRound()).isNull();
  }

  @Test
  @DisplayName("Blocks: numbered from 1, contiguous lines, known blocks")
  void blocks() {
    Wod ok = wod(ScoreType.REPS, null, 3);
    ok.getBlocks().addAll(List.of(block(1), block(2)));
    ok.getMovements().get(0).getRules().setBlockIndex(1);
    ok.getMovements().get(1).getRules().setBlockIndex(1);
    ok.getMovements().get(2).getRules().setBlockIndex(2);
    ok.getRules().setBlocksRepeat(true);
    assertThatCode(() -> WodModelRules.normalizeAndCheck(ok)).doesNotThrowAnyException();
    assertThat(ok.getRules().isBlocksRepeat()).isTrue();

    Wod gap = wod(ScoreType.REPS, null, 1);
    gap.getBlocks().addAll(List.of(block(1), block(3)));
    assertRefused(gap, "error.wod.blocks.numbering");

    Wod split = wod(ScoreType.REPS, null, 3);
    split.getBlocks().addAll(List.of(block(1), block(2)));
    split.getMovements().get(0).getRules().setBlockIndex(1);
    split.getMovements().get(1).getRules().setBlockIndex(2);
    split.getMovements().get(2).getRules().setBlockIndex(1);
    assertRefused(split, "error.wod.blocks.contiguous");

    Wod unknown = wod(ScoreType.REPS, null, 1);
    unknown.getMovements().getFirst().getRules().setBlockIndex(1);
    assertRefused(unknown, "error.wod.blocks.unknown");
  }

  @Test
  @DisplayName("Repeating blocks without blocks is dropped")
  void blocksRepeat_WithoutBlocks_Dropped() {
    Wod w = wod(ScoreType.REPS, null, 1);
    w.getRules().setBlocksRepeat(true);
    WodModelRules.normalizeAndCheck(w);
    assertThat(w.getRules().isBlocksRepeat()).isFalse();
  }

  @Test
  @DisplayName("Relay groups add up to the team size and fit the imposed composition")
  void groups() {
    Wod ok = wod(ScoreType.TIME, 4, 2);
    ok.getRules().setTeamMen(2);
    ok.getRules().setTeamWomen(2);
    ok.getTeamGroups().addAll(List.of(group(1, 2, 1, 1), group(2, 2, 1, 1)));
    ok.getMovements().get(1).getRules().setGroupIndex(2);
    assertThatCode(() -> WodModelRules.normalizeAndCheck(ok)).doesNotThrowAnyException();

    Wod size = wod(ScoreType.TIME, 4, 1);
    size.getTeamGroups().addAll(List.of(group(1, 2, null, null), group(2, 1, null, null)));
    assertRefused(size, "error.wod.team.groups.size");

    Wod sexes = wod(ScoreType.TIME, 4, 1);
    sexes.getRules().setTeamMen(2);
    sexes.getRules().setTeamWomen(2);
    sexes.getTeamGroups().addAll(List.of(group(1, 2, 2, 0), group(2, 2, 1, 1)));
    assertRefused(sexes, "error.wod.team.groups.composition");

    Wod unknown = wod(ScoreType.TIME, 2, 1);
    unknown.getTeamGroups().add(group(1, 2, null, null));
    unknown.getMovements().getFirst().getRules().setGroupIndex(2);
    assertRefused(unknown, "error.wod.team.groups.unknown");
  }

  @Test
  @DisplayName("Imposed composition: both counts, adding up to the team size")
  void composition() {
    Wod half = wod(ScoreType.TIME, 2, 1);
    half.getRules().setTeamMen(1);
    assertRefused(half, "error.wod.team.composition");

    Wod wrong = wod(ScoreType.TIME, 4, 1);
    wrong.getRules().setTeamMen(1);
    wrong.getRules().setTeamWomen(1);
    assertRefused(wrong, "error.wod.team.composition");

    Wod noWomen = wod(ScoreType.TIME, 2, 1);
    noWomen.getRules().setTeamMen(2);
    noWomen.getRules().setTeamWomen(0);
    noWomen.getMovements().getFirst().getRules().setPerformedBy(PerformedBy.WOMEN);
    assertRefused(noWomen, "error.wod.team.performed.by");
  }

  @Test
  @DisplayName("Line splits agree with the team mode: no 'each' in synchro, no split on a team max (6.3)")
  void teamSplit_FitsMode() {
    Wod synchro = wod(ScoreType.TIME, 2, 1);
    synchro.setTeamMode(Wod.TeamMode.SYNCHRO);
    synchro.getMovements().getFirst().setTeamSplit(WodMovement.TeamSplit.TOGETHER);
    assertThatCode(() -> WodModelRules.normalizeAndCheck(synchro)).doesNotThrowAnyException();
    synchro.getMovements().getFirst().setTeamSplit(WodMovement.TeamSplit.EACH);
    assertRefused(synchro, "error.wod.team.split");

    Wod max = wod(ScoreType.WEIGHT, 2, 1);
    max.setWodType(Wod.WodType.FOR_LOAD);
    max.setStructure(Wod.WodStructure.MAX);
    max.getMovements().getFirst().setTeamSplit(WodMovement.TeamSplit.EACH);
    assertRefused(max, "error.wod.team.split");
  }

  @Test
  @DisplayName("Without team, the team rules are cleared")
  void noTeam_ClearsTeamRules() {
    Wod w = wod(ScoreType.TIME, null, 1);
    w.getRules().setTeamMen(1);
    w.getRules().setRelayHandover(RelayHandover.EVERY_ROUND);
    w.getTeamGroups().add(group(1, 2, null, null));
    w.getMovements().getFirst().getRules().setGroupIndex(1);
    WodModelRules.normalizeAndCheck(w);
    assertThat(w.getRules().getTeamMen()).isNull();
    assertThat(w.getRules().getRelayHandover()).isNull();
    assertThat(w.getTeamGroups()).isEmpty();
    assertThat(w.getMovements().getFirst().getRules().getGroupIndex()).isNull();
  }

  @Test
  @DisplayName("Higher is better: time scores only")
  void higherIsBetter_TimeOnly() {
    Wod reps = wod(ScoreType.REPS, null, 1);
    reps.getRules().setHigherIsBetter(true);
    assertRefused(reps, "error.wod.higher.is.better.time");

    Wod time = wod(ScoreType.TIME, null, 1);
    time.getRules().setHigherIsBetter(true);
    assertThatCode(() -> WodModelRules.normalizeAndCheck(time)).doesNotThrowAnyException();
  }

  @Test
  @DisplayName("A line is not both removed from and added to the Scaled version")
  void scaledFlags_Exclusive() {
    Wod w = wod(ScoreType.TIME, null, 1);
    w.getMovements().getFirst().getRules().setScaledRemoved(true);
    w.getMovements().getFirst().getRules().setScaledOnly(true);
    assertRefused(w, "error.wod.line.scaled.exclusive");
  }

  @Test
  @DisplayName("Carried load on all lines marks every line; no load clears its details")
  void carriedLoad() {
    Wod all = wod(ScoreType.TIME, null, 1);
    all.setCarriedLoad(20.0);
    all.getMovements().getFirst().getRules().setCarriesLoad(true);
    all.getMovements().getFirst().getRules().setCarriesLoad(false);
    WodModelRules.normalizeAndCheck(all);
    assertThat(all.getMovements().getFirst().getRules().isCarriesLoad()).isTrue();

    Wod some = wod(ScoreType.TIME, null, 1);
    some.setCarriedLoad(20.0);
    some.getRules().setCarriedLoadAllLines(false);
    some.getMovements().getFirst().getRules().setCarriesLoad(true);
    WodModelRules.normalizeAndCheck(some);
    assertThat(some.getMovements().getFirst().getRules().isCarriesLoad()).isTrue();

    Wod none = wod(ScoreType.TIME, null, 1);
    none.getMovements().getFirst().getRules().setCarriesLoad(true);
    none.getRules().setCarriedLoadOptional(true);
    none.getRules().setCarriedLoadAllLines(false);
    WodModelRules.normalizeAndCheck(none);
    assertThat(none.getRules().isCarriedLoadOptional()).isFalse();
    assertThat(none.getRules().isCarriedLoadAllLines()).isTrue();
    assertThat(none.getMovements().getFirst().getRules().isCarriesLoad()).isFalse();
  }

  @Test
  @DisplayName("Score options refused where they cannot act (lot E 6.1, 6.2, 7.1, 7.5)")
  void scoreOptions() {
    // Sum of round times: a time score only
    Wod amrap = wod(ScoreType.REPS, null, 1);
    amrap.getRules().setScoreMode(ScoreMode.SUM_OF_ROUND_TIMES);
    assertRefused(amrap, "error.wod.format.score");

    // A team score summing the members' loads: a load score only
    Wod team = wod(ScoreType.TIME, 2, 1);
    team.getRules().setTeamScoreMode(TeamScoreMode.TOTAL_LOAD_LIFTED);
    assertRefused(team, "error.wod.format.score");
    team.setScoreType(ScoreType.LOAD);
    assertThatCode(() -> WodModelRules.normalizeAndCheck(team)).doesNotThrowAnyException();

    // Sum of the group times: a time with relay groups
    team.setScoreType(ScoreType.TIME);
    team.getRules().setTeamScoreMode(TeamScoreMode.SUM_OF_GROUP_TIMES);
    assertRefused(team, "error.wod.format.score");

    // A relay handing over every round needs rounds
    team.getRules().setTeamScoreMode(null);
    team.getRules().setRelayHandover(RelayHandover.EVERY_ROUND);
    assertRefused(team, "error.wod.option.rounds");
    team.setRounds(5);
    assertThatCode(() -> WodModelRules.normalizeAndCheck(team)).doesNotThrowAnyException();

    // A time gained every N rounds needs rounds, at the end of a block needs blocks
    Wod chipper = wod(ScoreType.TIME, null, 1);
    chipper.getRules().setTimeGainSeconds(60);
    chipper.getRules().setTimeGainEveryRounds(2);
    assertRefused(chipper, "error.wod.option.rounds");
    chipper.getRules().setTimeGainEveryRounds(null);
    assertRefused(chipper, "error.wod.option.rounds");
    chipper.setRounds(4);
    chipper.getRules().setTimeGainEveryRounds(2);
    assertThatCode(() -> WodModelRules.normalizeAndCheck(chipper)).doesNotThrowAnyException();
    // A Death by's rounds are those of each window (D253): no option acting on rounds
    chipper.setStructure(WodStructure.DEATH_BY);
    chipper.setRounds(2);
    assertRefused(chipper, "error.wod.option.rounds");
  }

  @Test
  @DisplayName("Distances per round: written a-b-c, the first one is the line's distance; anything else refused")
  void distanceScheme() {
    Wod run = wod(ScoreType.TIME, null, 1);
    WodMovement line = run.getMovements().getFirst();
    line.getRules().setDistanceScheme(" 200 - 400-0.5 ");
    WodModelRules.normalizeAndCheck(run);
    assertThat(line.getRules().getDistanceScheme()).isEqualTo("200-400-0.5");
    assertThat(line.getDistance()).isEqualTo(200.0);
    assertThat(line.getDistanceUnit()).isEqualTo(Unit.METERS);

    line.getRules().setDistanceScheme("  ");
    WodModelRules.normalizeAndCheck(run);
    assertThat(line.getRules().getDistanceScheme()).isNull();

    line.getRules().setDistanceScheme("400");
    assertRefused(run, "error.wod.line.distance.scheme");
    line.getRules().setDistanceScheme("400 m then 800");
    assertRefused(run, "error.wod.line.distance.scheme");
  }

  @Test
  @DisplayName("An EMOM in rotation needs two stations at least (10.4)")
  void rotationNeedsStations() {
    Wod one = wod(ScoreType.NONE, null, 1);
    one.getRules().setRotating(true);
    assertRefused(one, "error.wod.rotation.lines");
    Wod two = wod(ScoreType.NONE, null, 2);
    two.getRules().setRotating(true);
    assertThatCode(() -> WodModelRules.normalizeAndCheck(two)).doesNotThrowAnyException();
  }

  @Test
  @DisplayName("Athletes on an implement: team WODs only, never more than the team (M1)")
  void athletesOnImplement() {
    Wod solo = wod(ScoreType.TIME, null, 1);
    solo.getMovements().get(0).getRules().setAthletesOnImplement(4);
    WodModelRules.normalizeAndCheck(solo);
    assertThat(solo.getMovements().get(0).getRules().getAthletesOnImplement()).isNull();

    Wod team = wod(ScoreType.TIME, 4, 1);
    team.getMovements().get(0).getRules().setAthletesOnImplement(4);
    assertThatCode(() -> WodModelRules.normalizeAndCheck(team)).doesNotThrowAnyException();

    Wod tooMany = wod(ScoreType.TIME, 4, 1);
    tooMany.getMovements().get(0).getRules().setAthletesOnImplement(6);
    assertRefused(tooMany, "error.wod.team.athletes.on.implement");
  }

  @Test
  @DisplayName("A women's distance needs the line's distance (D242)")
  void womenDistance() {
    Wod ok = wod(ScoreType.TIME, null, 1);
    ok.getMovements().get(0).setDistance(800.0);
    ok.getMovements().get(0).getRules().setDistanceFemale(400.0);
    assertThatCode(() -> WodModelRules.normalizeAndCheck(ok)).doesNotThrowAnyException();

    Wod alone = wod(ScoreType.TIME, null, 1);
    alone.getMovements().get(0).getRules().setDistanceFemale(400.0);
    assertRefused(alone, "error.wod.line.distance.female");
  }

  @Test
  @DisplayName("Without a WOD followed, no tiebreak by it (M2)")
  void followsTiebreak_WithoutLink_Dropped() {
    Wod w = wod(ScoreType.TIME, null, 1);
    w.getRules().setFollowsTiebreak(true);
    WodModelRules.normalizeAndCheck(w);
    assertThat(w.getRules().isFollowsTiebreak()).isFalse();
  }
}
