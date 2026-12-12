package apex.stellar.aldebaran.service;

import apex.stellar.aldebaran.exception.InvalidWodException;
import apex.stellar.aldebaran.model.entities.LineRules;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.entities.WodBlock;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.entities.WodMovement.Segment;
import apex.stellar.aldebaran.model.entities.WodRules;
import apex.stellar.aldebaran.model.entities.WodTeamGroup;
import apex.stellar.aldebaran.model.enums.PerformedBy;
import apex.stellar.aldebaran.model.enums.RelayHandover;
import apex.stellar.aldebaran.model.enums.ScoreMode;
import apex.stellar.aldebaran.model.enums.TeamScoreMode;
import apex.stellar.aldebaran.model.enums.Unit;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Consistency of the WOD model of lot E (D198): blocks, relay groups, team composition, score
 * mode, carried load and official Scaled flags. Pure: no Spring, no database. Rules that only
 * clear a value that means nothing (a relay without team) normalize silently, like {@code
 * WodService.checkTeam}; contradictions are refused ({@link InvalidWodException}, 400).
 */
final class WodModelRules {

  private WodModelRules() {}

  /**
   * Normalizes and checks a WOD with its lines, blocks and team groups.
   *
   * @param wod The WOD about to be saved.
   * @throws InvalidWodException if the model is inconsistent.
   */
  static void normalizeAndCheck(Wod wod) {
    WodRules rules = wod.getRules();
    normalizeTeam(wod, rules);
    normalizeCarriedLoad(wod, rules);
    if (rules.getFollowsWodId() == null) {
      rules.setFollowsStartOffsetSeconds(null);
      rules.setFollowsSharedCap(false);
      rules.setFollowsTiebreak(false);
    }
    if (rules.getTimeGainSeconds() == null) {
      rules.setTimeGainEveryRounds(null);
    }
    checkScoreOptions(wod, rules);
    if (rules.isHigherIsBetter() && wod.getScoreType() != ScoreType.TIME) {
      throw new InvalidWodException("error.wod.higher.is.better.time");
    }
    // A rotation needs stations to rotate through (audit 10.4)
    if (rules.isRotating()
        && wod.getMovements().stream().filter(m -> m.getSegment() == Segment.MAIN).count() < 2) {
      throw new InvalidWodException("error.wod.rotation.lines");
    }
    checkBlocks(wod);
    checkGroups(wod);
    for (WodMovement line : wod.getMovements()) {
      LineRules lr = line.getRules();
      if (lr.isScaledRemoved() && lr.isScaledOnly()) {
        throw new InvalidWodException("error.wod.line.scaled.exclusive");
      }
      if (lr.getRepDistance() == null) {
        lr.setRepDistanceUnit(null);
      } else if (lr.getRepDistanceUnit() == null) {
        throw new InvalidWodException("error.wod.line.rep.distance.unit");
      }
      if (lr.getRepsIncrement() == null) {
        lr.setRepsIncrementEveryRounds(null);
      }
      normalizeDistanceScheme(line);
      // The women's distance (D242) reads in the line's unit: it needs the men's distance
      if (lr.getDistanceFemale() != null && line.getDistance() == null) {
        throw new InvalidWodException("error.wod.line.distance.female");
      }
    }
    computeRoundReps(wod, rules);
  }

  /**
   * A distance per round ("400-800-1200", D198): at least two positive numbers in the line's distance
   * unit, written "a-b-c"; the line's distance is the first round's when it has none, so that the
   * line counts a distance. Blank: none.
   */
  private static void normalizeDistanceScheme(WodMovement line) {
    LineRules lr = line.getRules();
    String scheme = lr.getDistanceScheme();
    if (scheme == null || scheme.isBlank()) {
      lr.setDistanceScheme(null);
      return;
    }
    List<Double> values = LinePrescription.distances(scheme);
    if (values == null) {
      throw new InvalidWodException("error.wod.line.distance.scheme");
    }
    lr.setDistanceScheme(
        values.stream()
            .map(v -> v % 1 == 0 ? String.valueOf(v.longValue()) : String.valueOf(v))
            .collect(Collectors.joining("-")));
    if (line.getDistance() == null) {
      line.setDistance(values.getFirst());
    }
    if (line.getDistanceUnit() == null) {
      line.setDistanceUnit(Unit.METERS);
    }
  }

  /**
   * Reps of one AMRAP round, men's and women's (lot E 4.7), so that a score typed as rounds + reps
   * converts with the athlete's own round. Only regular rounds have one: an AMRAP › Rounds scored in
   * reps, without blocks, no max line, no reps added along the rounds; any other WOD has none. When
   * every line of the rounds is a plain number of reps or calories, Aldebaran works the round out
   * (the women's reps or calories when they differ), whatever the request said; when a line is a
   * distance or a time, the round counts it as the WOD says (the Open counts a meter rowed or a 5-ft
   * lunge section as a rep), so the request's values are kept.
   */
  static void computeRoundReps(Wod wod, WodRules rules) {
    if (wod.getWodType() != WodType.AMRAP
        || wod.getStructure() != WodStructure.ROUNDS
        || wod.getScoreType() != ScoreType.REPS
        || !wod.getBlocks().isEmpty()) {
      wod.setRepsPerRound(null);
      rules.setRepsPerRoundFemale(null);
      return;
    }
    int menTotal = 0;
    int womenTotal = 0;
    boolean any = false;
    boolean measured = false;
    for (WodMovement line : wod.getMovements()) {
      if (line.getSegment() != Segment.MAIN) {
        continue;
      }
      any = true;
      LineRules lr = line.getRules();
      Integer reps = plainNumber(line.getRepsScheme());
      if (lr.isMaxReps() || lr.getRepsIncrement() != null) {
        // Rounds are not equal
        wod.setRepsPerRound(null);
        rules.setRepsPerRoundFemale(null);
        return;
      } else if (reps != null) {
        Integer female = plainNumber(lr.getRepsSchemeFemale());
        menTotal += reps;
        womenTotal += female != null ? female : reps;
      } else if (line.getCalories() != null) {
        menTotal += line.getCalories();
        womenTotal +=
            line.getCaloriesFemale() != null ? line.getCaloriesFemale() : line.getCalories();
      } else {
        measured = true;
      }
    }
    if (measured) {
      // A distance or a time in the round: counted as the WOD says (kept as written)
      return;
    }
    boolean found = any && menTotal > 0;
    wod.setRepsPerRound(found ? menTotal : null);
    rules.setRepsPerRoundFemale(
        found && womenTotal > 0 && womenTotal != menTotal ? womenTotal : null);
  }

  private static Integer plainNumber(String text) {
    return text != null && text.trim().matches("\\d{1,6}") ? Integer.valueOf(text.trim()) : null;
  }

  /**
   * Options that only act with a given score or structure are refused elsewhere (lot E 6.1, 6.2,
   * 7.1, 7.5): the sum of round times ranks a time; a team score summing the members' loads ranks a
   * load, the sum of the group times a time with relay groups; a relay handing over every round and
   * a time gained every N rounds need rounds, a time gained at the end of a block needs blocks.
   */
  private static void checkScoreOptions(Wod wod, WodRules rules) {
    ScoreType score = wod.getScoreType();
    // A Death by's rounds are those of each window (D253), not rounds the score options act on
    boolean rounds =
        (wod.getRounds() != null && wod.getStructure() != WodStructure.DEATH_BY)
            || wod.getStructure() == WodStructure.ROUNDS;
    if (rules.getScoreMode() == ScoreMode.SUM_OF_ROUND_TIMES && score != ScoreType.TIME) {
      throw new InvalidWodException("error.wod.format.score", rules.getScoreMode());
    }
    TeamScoreMode team = rules.getTeamScoreMode();
    if (wod.getTeamSize() != null && team != null) {
      boolean fits =
          team == TeamScoreMode.SUM_OF_GROUP_TIMES
              ? score == ScoreType.TIME && !wod.getTeamGroups().isEmpty()
              : score == ScoreType.WEIGHT || score == ScoreType.LOAD;
      if (!fits) {
        throw new InvalidWodException("error.wod.format.score", team);
      }
    }
    if (wod.getTeamSize() != null
        && rules.getRelayHandover() == RelayHandover.EVERY_ROUND
        && !rounds) {
      throw new InvalidWodException("error.wod.option.rounds", rules.getRelayHandover());
    }
    if (rules.getTimeGainSeconds() != null) {
      boolean everyRounds = rules.getTimeGainEveryRounds() != null;
      if (everyRounds ? !rounds : wod.getBlocks().isEmpty()) {
        throw new InvalidWodException("error.wod.option.rounds", "TIME_GAIN");
      }
    }
  }

  /** Without a team, no composition, group, relay or team score; with one, a coherent count. */
  private static void normalizeTeam(Wod wod, WodRules rules) {
    if (wod.getTeamSize() == null) {
      rules.setTeamMen(null);
      rules.setTeamWomen(null);
      rules.setTeamScoreMode(null);
      rules.setRelayHandover(null);
      wod.getTeamGroups().clear();
      for (WodMovement line : wod.getMovements()) {
        line.getRules().setGroupIndex(null);
        line.getRules().setWorkersAtOnce(null);
        line.getRules().setAthletesOnImplement(null);
        line.getRules().setPerformedBy(null);
        line.getRules().setPartnerHoldLine(null);
      }
      return;
    }
    Integer men = rules.getTeamMen();
    Integer women = rules.getTeamWomen();
    if ((men == null) != (women == null)
        || (men != null && men + women != wod.getTeamSize())) {
      throw new InvalidWodException("error.wod.team.composition");
    }
    for (WodMovement line : wod.getMovements()) {
      LineRules lr = line.getRules();
      if (lr.getWorkersAtOnce() != null && lr.getWorkersAtOnce() > wod.getTeamSize()) {
        throw new InvalidWodException("error.wod.team.workers");
      }
      if (lr.getAthletesOnImplement() != null && lr.getAthletesOnImplement() > wod.getTeamSize()) {
        throw new InvalidWodException("error.wod.team.athletes.on.implement");
      }
      if (lr.getPerformedBy() != null && men != null) {
        int available = lr.getPerformedBy() == PerformedBy.MEN ? men : women;
        if (available == 0) {
          throw new InvalidWodException("error.wod.team.performed.by");
        }
      }
      if (!splitFits(wod, line.getTeamSplit())) {
        throw new InvalidWodException("error.wod.team.split", line.getTeamSplit());
      }
    }
  }

  /**
   * A line's team split agrees with the team mode (lot E 6.3): in synchro every athlete works at once,
   * never one after the other nor each on their own; a team max is each member's own max, no split.
   */
  static boolean splitFits(Wod wod, WodMovement.TeamSplit split) {
    if (split == null || split == WodMovement.TeamSplit.TOTAL) {
      return true;
    }
    if (wod.getWodType() == WodType.FOR_LOAD && wod.getStructure() == WodStructure.MAX) {
      return false;
    }
    return wod.getTeamMode() != Wod.TeamMode.SYNCHRO
        || (split != WodMovement.TeamSplit.EACH && split != WodMovement.TeamSplit.EACH_IN_TURN);
  }

  /**
   * The carried load's details mean nothing without a load. Each line says whether it carries the
   * load (every line when the load is on all of them), so the balance reads the line alone.
   */
  private static void normalizeCarriedLoad(Wod wod, WodRules rules) {
    boolean load = wod.getCarriedLoad() != null && wod.getCarriedLoad() > 0;
    if (!load) {
      rules.setCarriedLoadType(null);
      rules.setCarriedLoadOptional(false);
      rules.setCarriedLoadAllLines(true);
      wod.getMovements().forEach(line -> line.getRules().setCarriesLoad(false));
    } else if (rules.isCarriedLoadAllLines()) {
      wod.getMovements().forEach(line -> line.getRules().setCarriesLoad(true));
    }
  }

  /**
   * Blocks are numbered 1..n, every line's block exists and the lines of a block are contiguous
   * (block numbers never go down along the order of the lines). Repeating blocks needs blocks.
   */
  private static void checkBlocks(Wod wod) {
    List<WodBlock> blocks = wod.getBlocks();
    Set<Integer> indices = new HashSet<>();
    blocks.forEach(b -> indices.add(b.getBlockIndex()));
    for (int i = 1; i <= blocks.size(); i++) {
      if (!indices.contains(i)) {
        throw new InvalidWodException("error.wod.blocks.numbering");
      }
    }
    if (blocks.isEmpty()) {
      wod.getRules().setBlocksRepeat(false);
    }
    int last = 0;
    List<WodMovement> ordered =
        wod.getMovements().stream()
            .sorted(Comparator.comparing(WodMovement::getOrderIndex, Comparator.nullsLast(Comparator.naturalOrder())))
            .toList();
    for (WodMovement line : ordered) {
      Integer block = line.getRules().getBlockIndex();
      if (block == null) {
        continue;
      }
      if (!indices.contains(block)) {
        throw new InvalidWodException("error.wod.blocks.unknown");
      }
      if (block < last) {
        throw new InvalidWodException("error.wod.blocks.contiguous");
      }
      last = block;
    }
  }

  /**
   * Relay groups: numbered 1..n, their sizes add up to the team size, their sexes fit the imposed
   * composition, and every line's group exists.
   */
  private static void checkGroups(Wod wod) {
    List<WodTeamGroup> groups = wod.getTeamGroups();
    if (groups.isEmpty()) {
      wod.getMovements().forEach(line -> line.getRules().setGroupIndex(null));
      return;
    }
    Set<Integer> indices = new HashSet<>();
    int size = 0;
    int men = 0;
    int women = 0;
    for (WodTeamGroup g : groups) {
      indices.add(g.getGroupIndex());
      size += g.getSize();
      int gm = g.getMen() == null ? 0 : g.getMen();
      int gw = g.getWomen() == null ? 0 : g.getWomen();
      if (gm + gw > g.getSize()) {
        throw new InvalidWodException("error.wod.team.groups.composition");
      }
      men += gm;
      women += gw;
    }
    for (int i = 1; i <= groups.size(); i++) {
      if (!indices.contains(i)) {
        throw new InvalidWodException("error.wod.team.groups.numbering");
      }
    }
    if (size != wod.getTeamSize()) {
      throw new InvalidWodException("error.wod.team.groups.size");
    }
    WodRules rules = wod.getRules();
    if (rules.getTeamMen() != null && (men > rules.getTeamMen() || women > rules.getTeamWomen())) {
      throw new InvalidWodException("error.wod.team.groups.composition");
    }
    for (WodMovement line : wod.getMovements()) {
      Integer group = line.getRules().getGroupIndex();
      if (group != null && !indices.contains(group)) {
        throw new InvalidWodException("error.wod.team.groups.unknown");
      }
    }
  }
}
