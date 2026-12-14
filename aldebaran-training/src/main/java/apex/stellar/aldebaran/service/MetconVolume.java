package apex.stellar.aldebaran.service;

import apex.stellar.aldebaran.model.entities.PerSet;
import apex.stellar.aldebaran.model.entities.Score;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.WodBlock;
import apex.stellar.aldebaran.model.entities.WodMovement.Segment;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.enums.Division;
import apex.stellar.aldebaran.model.enums.Measure;
import apex.stellar.aldebaran.model.enums.Unit;
import apex.stellar.aldebaran.service.LinePrescription.Kind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Equivalent sets of each line of a metcon (D121), before the team share (D128). Rules, the first
 * that answers: a readable prescription of a finished WOD; a quantity the score decides (AMRAP,
 * capped For Time, open ladder) unrolled in line order; {@code max} lines sharing the score; else
 * the work time, one set per minute shared by the lines' value in a round; nothing readable = 0.
 */
final class MetconVolume {

  /** Tabata defaults: 8 rounds of 20 s work and 10 s rest. */
  static final int TABATA_ROUNDS = 8;

  static final int TABATA_WORK = 20;
  static final int TABATA_REST = 10;

  /** Guard against a round that consumes no rep of the score. */
  private static final int MAX_ROUNDS = 2000;

  private MetconVolume() {}

  /** A line and how it reads. */
  private record Line(
      WodMovement line, LinePrescription prescription, PerSet perSet, double womenScale) {

    /**
     * Sets of an amount in the line's unit. Repetitions over a course length (a shuttle run, one rep
     * = out and back) count their meters against the meters of one set, so a longer shuttle weighs
     * more than the usual 15 m (450 m = 30 reps); without a meters value they count as reps.
     */
    double sets(double amount) {
      double meters = metersPerRep();
      if (meters > 0) {
        return amount * meters / perSet.meters();
      }
      Integer value = prescription.measure().of(perSet);
      double scale =
          switch (prescription.measure()) {
            case CALORIES, METERS -> womenScale;
            default -> 1;
          };
      return value == null || value <= 0 ? 0 : amount * scale / value;
    }

    private double metersPerRep() {
      if (prescription.measure() != Measure.REPS
          || line.getLength() == null
          || line.getLength() <= 0
          || perSet.meters() == null
          || perSet.meters() <= 0) {
        return 0;
      }
      Unit unit = line.getLengthUnit() != null ? line.getLengthUnit() : Unit.METERS;
      return 2 * unit.toBase(line.getLength());
    }
  }

  /**
   * Equivalent sets per line.
   *
   * @param wod The WOD, with its lines and their movements.
   * @param score The score, or null for a block checked without score (prescription).
   * @param division The athlete's division (women's calories), or null.
   * @return Sets per line, in line order; unreadable lines count 0.
   */
  static Map<WodMovement, Double> sets(Wod wod, @Nullable Score score, @Nullable Division division) {
    return sets(
        wod,
        wod.getMovements().stream().sorted(BalanceCalculator.LINE_ORDER).toList(),
        Map.of(),
        score,
        division);
  }

  /**
   * Equivalent sets per line, from the lines as done (lot S, D148).
   *
   * @param wod The WOD (format, rounds, time).
   * @param doneLines Its lines as done, in the order the balance reads them.
   * @param maxCounts Reps counted on "max" lines, by WOD line ID (D147).
   * @param score The score, or null for a block checked without score (prescription).
   * @param division The athlete's division (women's calories), or null.
   * @return Sets per line done, in line order; unreadable lines count 0.
   */
  static Map<WodMovement, Double> sets(
      Wod wod,
      List<WodMovement> doneLines,
      Map<Long, Integer> maxCounts,
      @Nullable Score score,
      @Nullable Division division) {
    Map<WodMovement, Double> sets = setsOf(wod, doneLines, maxCounts, score, division);
    // A partner holds a line while the other works (a Hold: stabilization, no volume; D198)
    Set<Integer> holds = new HashSet<>();
    doneLines.forEach(
        l -> {
          if (l.getRules().getPartnerHoldLine() != null) {
            holds.add(l.getRules().getPartnerHoldLine());
          }
        });
    sets.replaceAll((line, value) -> holds.contains(line.getOrderIndex()) ? 0.0 : value);
    return sets;
  }

  private static Map<WodMovement, Double> setsOf(
      Wod wod,
      List<WodMovement> doneLines,
      Map<Long, Integer> maxCounts,
      @Nullable Score score,
      @Nullable Division division) {
    List<Line> lines = new ArrayList<>();
    for (WodMovement line : doneLines) {
      LinePrescription prescription = prescription(wod, line, division);
      lines.add(
          new Line(
              line,
              prescription,
              CatalogRules.perSet(line),
              womenScale(line, division, prescription.measure())));
    }
    Map<WodMovement, Double> sets = new LinkedHashMap<>();
    lines.forEach(l -> sets.put(l.line(), 0.0));
    if (lines.isEmpty()) {
      return sets;
    }
    if (wod.getWodType() == WodType.TABATA) {
      int seconds = tabataRounds(wod) * (wod.getWorkSeconds() != null ? wod.getWorkSeconds() : TABATA_WORK);
      for (Line l : lines) {
        double own =
            l.prescription().measure() == Measure.SECONDS && l.prescription().readable()
                ? l.prescription().total()
                : seconds;
        Integer perSet = Measure.SECONDS.of(l.perSet());
        sets.put(l.line(), perSet == null ? 0 : own / perSet);
      }
      return sets;
    }
    int rounds = rounds(wod, score);
    if (isMaxTest(wod) && lines.stream().anyMatch(l -> l.prescription().kind() == Kind.MAX)) {
      // A max test: its max lines read the score, the others as prescribed
      for (Line l : lines) {
        sets.put(
            l.line(),
            l.prescription().kind() == Kind.MAX
                ? maxTestSets(wod, l, score)
                : l.sets(prescribed(wod, l, rounds)));
      }
      return sets;
    }
    Integer scoreReps = scoreReps(score);
    List<Line> maxLines = lines.stream().filter(l -> l.prescription().kind() == Kind.MAX).toList();
    boolean dependsOnScore =
        wod.getWodType() == WodType.AMRAP
            || (wod.getRules().isBlocksRepeat() && !wod.getBlocks().isEmpty())
            || (wod.getWodType() == WodType.FOR_TIME
                && score != null
                && Boolean.TRUE.equals(score.getTimeCapped()))
            || (wod.getWodType() != WodType.EMOM
                && lines.stream().anyMatch(l -> l.prescription().kind() == Kind.OPEN_LADDER));

    if (!maxLines.isEmpty()) {
      // Rule 3: the reps counted on a max line (D147), the rest of the score's reps shared
      // equally by the other max lines; the others as prescribed
      List<Line> uncounted =
          maxLines.stream().filter(l -> !maxCounts.containsKey(l.line().getId())).toList();
      int counted =
          maxLines.stream()
              .mapToInt(l -> maxCounts.getOrDefault(l.line().getId(), 0))
              .sum();
      for (Line l : lines) {
        if (l.prescription().kind() == Kind.MAX) {
          Integer count = maxCounts.get(l.line().getId());
          if (count != null) {
            sets.put(l.line(), l.sets(count));
          } else {
            double rest = scoreReps == null ? 0 : Math.max(0, scoreReps - counted);
            sets.put(
                l.line(),
                uncounted.isEmpty() ? 0 : l.sets(rest / uncounted.size() * teamPart(wod, l.line())));
          }
        } else {
          sets.put(l.line(), l.sets(prescribed(wod, l, rounds) * rotationShare(wod, l, lines)));
        }
      }
      if (scoreReps == null && wod.getWodType() == WodType.AMRAP) {
        byWorkTime(wod, score, rounds, lines, sets);
      }
      return sets;
    }
    if (dependsOnScore) {
      if (scoreReps == null || !unroll(wod, rounds, scoreReps, lines, sets)) {
        byWorkTime(wod, score, rounds, lines, sets);
      }
      return sets;
    }
    double scale = deathByShare(wod, scoreReps, rounds, lines);
    for (Line l : lines) {
      double share = l.prescription().kind() == Kind.OPEN_LADDER ? scale : 1;
      sets.put(l.line(), l.sets(prescribed(wod, l, rounds) * rotationShare(wod, l, lines) * share));
    }
    return sets;
  }

  /**
   * Share of the ladder a Death by scored in reps really did: the windows reached include the one
   * only started, so the ladder lines count the score's reps, never more (D253).
   */
  private static double deathByShare(
      Wod wod, @Nullable Integer scoreReps, int rounds, List<Line> lines) {
    if (wod.getStructure() != WodStructure.DEATH_BY || scoreReps == null) {
      return 1;
    }
    double ladder =
        lines.stream()
            .filter(l -> l.prescription().kind() == Kind.OPEN_LADDER)
            .mapToDouble(l -> prescribed(wod, l, rounds))
            .sum();
    return ladder > scoreReps ? scoreReps / ladder : 1;
  }

  /**
   * An EMOM in rotation does one station per interval in turn (audit 10.4): each main line is done
   * in 1/N of the intervals; buy-in and cash-out lines once.
   */
  private static double rotationShare(Wod wod, Line l, List<Line> lines) {
    if (wod.getWodType() != WodType.EMOM
        || !wod.getRules().isRotating()
        || l.line().getSegment() != Segment.MAIN) {
      return 1;
    }
    long stations = lines.stream().filter(x -> x.line().getSegment() == Segment.MAIN).count();
    return stations > 1 ? 1.0 / stations : 1;
  }

  /**
   * A line in calories counts on its men's value (D151): "15/10 cal" is the same effort for both,
   * so a woman's 10 cal are worth the men's 15. A women's distance (D242) reads the same way.
   */
  private static double womenScale(
      WodMovement line, @Nullable Division division, Measure measure) {
    if (division != Division.WOMEN) {
      return 1;
    }
    // The pair of what the line is read in: a row "20/15 cal" also given "500/400 m" reads one of them
    if (measure == Measure.CALORIES
        && line.getCalories() != null
        && line.getCaloriesFemale() != null
        && line.getCalories() > 0
        && line.getCaloriesFemale() > 0) {
      return (double) line.getCalories() / line.getCaloriesFemale();
    }
    Double female = line.getRules().getDistanceFemale();
    if (measure == Measure.METERS
        && line.getDistance() != null && female != null && line.getDistance() > 0 && female > 0) {
      return line.getDistance() / female;
    }
    return 1;
  }

  /**
   * How a line reads. A line without quantity of its own takes what its WOD gives: the reps shared by
   * every line (a For Time scheme or ladder written once on the WOD, lot E), the WOD's ladder (Death
   * by), or the score of a max test (For Quality › Max).
   */
  static LinePrescription prescription(
      Wod wod, WodMovement line, @Nullable Division division) {
    LinePrescription read = LinePrescription.of(line, division);
    if (read.readable()) {
      return read;
    }
    boolean noText = line.getRepsScheme() == null || line.getRepsScheme().isBlank();
    String shared = sharedReps(wod);
    if (noText && shared != null) {
      LinePrescription scheme = LinePrescription.ofText(shared, line);
      if (scheme.readable()) {
        return scheme;
      }
    }
    if (wod.getLadderStart() != null) {
      int step = wod.getLadderStep() != null ? wod.getLadderStep() : wod.getLadderStart();
      return new LinePrescription(Measure.REPS, Kind.OPEN_LADDER, List.of((double) wod.getLadderStart()), step);
    }
    if (noText && isMaxTest(wod)) {
      return LinePrescription.maxTest(scoreMeasure(wod));
    }
    return read;
  }

  /** The reps a For Time WOD shares with its lines (Schéma, Ladder by values), else null. */
  private static @Nullable String sharedReps(Wod wod) {
    boolean shares =
        wod.getWodType() == WodType.FOR_TIME
            && (wod.getStructure() == WodStructure.SCHEME || wod.getStructure() == WodStructure.LADDER);
    return shares && wod.getRepScheme() != null && !wod.getRepScheme().isBlank()
        ? wod.getRepScheme()
        : null;
  }

  /**
   * The part of a team score one member did on a line each member does (EACH, TOGETHER): the score
   * is the team's, and the balance shares only TOTAL lines (D128). 1 alone or on a TOTAL line.
   */
  private static double teamPart(Wod wod, WodMovement line) {
    boolean each = line.getTeamSplit() != null && line.getTeamSplit() != WodMovement.TeamSplit.TOTAL;
    return wod.getTeamSize() != null && wod.getTeamSize() > 1 && each ? 1.0 / wod.getTeamSize() : 1;
  }

  /** A max test (For Quality › Max): one attempt or a few, the score is the quantity. */
  private static boolean isMaxTest(Wod wod) {
    return wod.getWodType() == WodType.FOR_QUALITY && wod.getStructure() == WodStructure.MAX;
  }

  /** The unit of a max test's score: a held time, a distance, else reps. */
  private static Measure scoreMeasure(Wod wod) {
    if (wod.getScoreType() == ScoreType.TIME) {
      return Measure.SECONDS;
    }
    return wod.getScoreType() == ScoreType.DISTANCE ? Measure.METERS : Measure.REPS;
  }

  /**
   * Sets of a max test line read from its score (D121 rule 3): the time held, the distance or the
   * reps over the value of one set; without that value in the score, one set per attempt.
   */
  private static double maxTestSets(Wod wod, Line l, @Nullable Score score) {
    Double amount =
        score == null
            ? null
            : switch (l.prescription().measure()) {
              case SECONDS -> score.getTimeSeconds() == null ? null : score.getTimeSeconds().doubleValue();
              case METERS -> score.getTotalDistanceMeters();
              default -> {
                Integer reps = scoreReps(score);
                yield reps == null ? null : reps.doubleValue();
              }
            };
    if (amount != null && amount > 0 && l.prescription().measure().of(l.perSet()) != null) {
      return l.sets(amount * teamPart(wod, l.line()));
    }
    Integer attempts = wod.getRules().getAttemptsPerLift();
    return attempts != null && attempts > 0 ? attempts : 1;
  }

  /**
   * The prescribed amount of a line over the WOD (rule 1): its block's rounds for a line of a block
   * (D198), else the WOD's; times its sets (For Quality "5 x 5" = 5 sets of 5, never read from the
   * WOD's free text).
   */
  private static double prescribed(Wod wod, Line l, int wodRounds) {
    LinePrescription p = l.prescription();
    if (!p.readable() || p.kind() == Kind.MAX) {
      return 0;
    }
    Integer lineSets = l.line().getSets();
    int sets = lineSets != null && lineSets > 1 && p.kind() == Kind.FIXED && p.values().size() == 1
            ? lineSets
            : 1;
    return sets * prescribedOnce(l, blockRounds(wod, l.line(), wodRounds)) * windowRounds(wod, p);
  }

  /** Rounds of the lines in each window of a Death by (Open 14.2: two, D253), else 1. */
  private static int windowRounds(Wod wod, LinePrescription p) {
    return wod.getStructure() == WodStructure.DEATH_BY
            && p.kind() == Kind.OPEN_LADDER
            && wod.getRounds() != null
            && wod.getRounds() > 1
        ? wod.getRounds()
        : 1;
  }

  /** Rounds of a line: its block's (1 by default), else the WOD's. */
  private static int blockRounds(Wod wod, WodMovement line, int wodRounds) {
    Integer index = line.getRules().getBlockIndex();
    if (index == null) {
      return wodRounds;
    }
    return wod.getBlocks().stream()
        .filter(b -> index.equals(b.getBlockIndex()))
        .findFirst()
        .map(b -> b.getRounds() != null && b.getRounds() > 0 ? b.getRounds() : 1)
        .orElse(wodRounds);
  }

  private static double prescribedOnce(Line l, int rounds) {
    LinePrescription p = l.prescription();
    if (p.isScheme()) {
      return p.total();
    }
    if (p.kind() == Kind.OPEN_LADDER) {
      double total = 0;
      for (int k = 0; k < rounds; k++) {
        total += p.valueAt(k);
      }
      return total;
    }
    boolean once = l.line().getSegment() != null && l.line().getSegment() != Segment.MAIN;
    return p.total() * (once ? 1 : rounds);
  }

  /**
   * Rule 2: the score's reps walked through the lines in order, whole rounds then the remainder. A
   * calorie is a rep; a distance or time line is worth the rest of the round ({@code repsPerRound}
   * minus the other lines).
   *
   * @return False when the score cannot be unrolled (a round worth no rep).
   */
  private static boolean unroll(
      Wod wod, int rounds, int scoreReps, List<Line> lines, Map<WodMovement, Double> sets) {
    List<Line> buyIn = segment(lines, Segment.BUY_IN);
    List<Line> main = segment(lines, Segment.MAIN);
    List<Line> buyOut = segment(lines, Segment.BUY_OUT);
    boolean endless = wod.getWodType() == WodType.AMRAP;
    int schemeRounds =
        main.stream().mapToInt(l -> l.prescription().isScheme() ? l.prescription().values().size() : 0).max().orElse(0);
    int roundCount = endless ? MAX_ROUNDS : Math.max(rounds, schemeRounds);
    double remaining = scoreReps;
    remaining = walk(buyIn, 0, wod, remaining, sets);
    if (!wod.getBlocks().isEmpty()) {
      // Blocks (D198): each block's rounds in turn, the blocks again when they repeat (17.2)
      boolean repeat = endless || wod.getRules().isBlocksRepeat();
      int passes = repeat ? MAX_ROUNDS : Math.max(rounds, 1);
      List<WodBlock> blocks =
          wod.getBlocks().stream().sorted(Comparator.comparing(WodBlock::getBlockIndex)).toList();
      for (int pass = 0; pass < passes && remaining > 0; pass++) {
        double before = remaining;
        for (WodBlock block : blocks) {
          List<Line> ofBlock =
              main.stream()
                  .filter(l -> block.getBlockIndex().equals(l.line().getRules().getBlockIndex()))
                  .toList();
          int blockRounds = block.getRounds() != null && block.getRounds() > 0 ? block.getRounds() : 1;
          for (int k = 0; k < blockRounds && remaining > 0; k++) {
            remaining = walk(ofBlock, k, wod, remaining, sets);
          }
        }
        List<Line> free = main.stream().filter(l -> l.line().getRules().getBlockIndex() == null).toList();
        remaining = walk(free, pass, wod, remaining, sets);
        if (remaining > 0 && remaining == before) {
          return false;
        }
      }
      if (!repeat && remaining > 0) {
        walk(buyOut, 0, wod, remaining, sets);
      }
      return true;
    }
    for (int k = 0; k < roundCount && remaining > 0; k++) {
      double before = remaining;
      remaining = walk(main, k, wod, remaining, sets);
      if (remaining > 0 && remaining == before) {
        return false;
      }
    }
    if (!endless && remaining > 0) {
      walk(buyOut, 0, wod, remaining, sets);
    }
    return true;
  }

  private static double walk(
      List<Line> lines, int k, Wod wod, double remaining, Map<WodMovement, Double> sets) {
    double repsOfRound = 0;
    int measured = 0;
    for (Line l : lines) {
      if (counted(l.prescription().measure())) {
        repsOfRound += l.prescription().valueAt(k);
      } else {
        measured++;
      }
    }
    double measuredValue =
        wod.getRepsPerRound() == null || measured == 0
            ? 0
            : Math.max(0, (wod.getRepsPerRound() - repsOfRound) / measured);
    for (Line l : lines) {
      if (remaining <= 0) {
        break;
      }
      double amount = l.prescription().valueAt(k);
      double worth = counted(l.prescription().measure()) ? amount : measuredValue;
      double part = worth <= 0 || worth <= remaining ? 1 : remaining / worth;
      sets.merge(l.line(), l.sets(amount * part), Double::sum);
      remaining -= worth * part;
    }
    return remaining;
  }

  private static boolean counted(Measure measure) {
    return measure == Measure.REPS || measure == Measure.CALORIES;
  }

  /**
   * Rule 4: one set per minute of work, shared by the lines' value in a round (AMRAP checked
   * without a score, capped work without reps).
   */
  private static void byWorkTime(
      Wod wod, @Nullable Score score, int rounds, List<Line> lines, Map<WodMovement, Double> sets) {
    double minutes = workSeconds(wod, score, rounds) / 60.0;
    double total = 0;
    Map<WodMovement, Double> weight = new LinkedHashMap<>();
    for (Line l : lines) {
      double w = l.prescription().readable() ? l.sets(l.prescription().valueAt(0)) : 0;
      weight.put(l.line(), w);
      total += w;
    }
    for (Line l : lines) {
      double share = total > 0 ? weight.get(l.line()) / total : 1.0 / lines.size();
      sets.put(l.line(), minutes * share);
    }
  }

  /**
   * The work time of a WOD, in seconds.
   *
   * @param wod The WOD.
   * @param score Its score, or null.
   * @param rounds The rounds done.
   * @return Seconds of work, 0 when the format gives none.
   */
  static int workSeconds(Wod wod, @Nullable Score score, int rounds) {
    return switch (wod.getWodType()) {
      case AMRAP -> wod.getTimeCapSeconds() != null ? wod.getTimeCapSeconds() : 0;
      case EMOM ->
          wod.getStructure() == WodStructure.INTERVALS && wod.getWorkSeconds() != null
              ? rounds
                  * (wod.getWorkSeconds() + (wod.getRestSeconds() != null ? wod.getRestSeconds() : 0))
              : rounds * (wod.getEmomInterval() != null ? wod.getEmomInterval() : 60);
      case TABATA ->
          tabataRounds(wod)
              * ((wod.getWorkSeconds() != null ? wod.getWorkSeconds() : TABATA_WORK)
                  + (wod.getRestSeconds() != null ? wod.getRestSeconds() : TABATA_REST));
      case FOR_TIME -> {
        if (score != null && Boolean.TRUE.equals(score.getTimeCapped()) && wod.getTimeCapSeconds() != null) {
          yield wod.getTimeCapSeconds();
        }
        yield score != null && score.getTimeSeconds() != null ? score.getTimeSeconds() : 0;
      }
      default -> 0;
    };
  }

  /** Rounds of a Tabata: stored in {@code emomRounds} (profile EMOM_ROUNDS), else 8. */
  static int tabataRounds(Wod wod) {
    if (wod.getEmomRounds() != null && wod.getEmomRounds() > 0) {
      return wod.getEmomRounds();
    }
    return wod.getRounds() != null && wod.getRounds() > 0 ? wod.getRounds() : TABATA_ROUNDS;
  }

  /**
   * Rounds of a WOD: done on the minute for an EMOM scored in rounds, else prescribed.
   *
   * @param wod The WOD.
   * @param score Its score, or null.
   * @return The rounds, at least 1.
   */
  static int rounds(Wod wod, @Nullable Score score) {
    // EMOM intervals keep their rounds in emomRounds (profile EMOM_ROUNDS), like Tabata
    if (wod.getWodType() == WodType.EMOM
        && wod.getStructure() == WodStructure.INTERVALS
        && wod.getEmomRounds() != null
        && wod.getEmomRounds() > 0) {
      return wod.getEmomRounds();
    }
    if (wod.getWodType() == WodType.EMOM && wod.getStructure() != WodStructure.INTERVALS) {
      if (score != null && wod.getScoreType() == ScoreType.ROUNDS && score.getRounds() != null) {
        return Math.max(0, score.getRounds());
      }
      if (wod.getStructure() == WodStructure.DEATH_BY) {
        // The windows reached; a Death by's rounds are those of each window, never windows
        Integer reps = scoreReps(score);
        if (reps != null && wod.getLadderStart() != null) {
          return deathByWindows(wod, reps);
        }
        return wod.getEmomRounds() != null && wod.getEmomRounds() > 0 ? wod.getEmomRounds() : 1;
      }
      if (wod.getEmomRounds() != null && wod.getEmomRounds() > 0) {
        return wod.getEmomRounds();
      }
      if (wod.getTimeCapSeconds() != null && wod.getEmomInterval() != null && wod.getEmomInterval() > 0) {
        return wod.getTimeCapSeconds() / wod.getEmomInterval();
      }
    }
    return wod.getRounds() != null && wod.getRounds() > 0 ? wod.getRounds() : 1;
  }

  /**
   * Windows of a Death by scored in total reps (Open 14.2): whole windows whose reps the score covers,
   * plus the window started. Each window asks its rung of the ladder from every line, its rounds times.
   */
  static int deathByWindows(Wod wod, int scoreReps) {
    int start = wod.getLadderStart();
    int step = wod.getLadderStep() != null ? wod.getLadderStep() : start;
    long lines =
        wod.getMovements().stream()
            .filter(m -> m.getSegment() == null || m.getSegment() == Segment.MAIN)
            .count();
    int windowRounds = wod.getRounds() != null && wod.getRounds() > 1 ? wod.getRounds() : 1;
    int perRung = (int) Math.max(1, lines) * windowRounds;
    int windows = 0;
    long done = 0;
    while (done < scoreReps && windows < 1000) {
      done += (long) (start + windows * step) * perRung;
      windows++;
    }
    return Math.max(1, windows);
  }

  /** Reps of a score: its reps, else its calories (a calorie is a rep). */
  private static @Nullable Integer scoreReps(@Nullable Score score) {
    if (score == null) {
      return null;
    }
    return score.getReps() != null ? score.getReps() : score.getTotalCalories();
  }

  private static List<Line> segment(List<Line> lines, Segment segment) {
    return lines.stream()
        .filter(l -> (l.line().getSegment() == null ? Segment.MAIN : l.line().getSegment()) == segment)
        .toList();
  }
}
