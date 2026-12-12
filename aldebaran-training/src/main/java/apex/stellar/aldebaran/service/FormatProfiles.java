package apex.stellar.aldebaran.service;

import static apex.stellar.aldebaran.model.enums.FormatField.ATTEMPTS;
import static apex.stellar.aldebaran.model.enums.FormatField.EMOM_INTERVAL;
import static apex.stellar.aldebaran.model.enums.FormatField.EMOM_ROUNDS;
import static apex.stellar.aldebaran.model.enums.FormatField.LADDER;
import static apex.stellar.aldebaran.model.enums.FormatField.LADDER_END;
import static apex.stellar.aldebaran.model.enums.FormatField.REPS_PER_ROUND;
import static apex.stellar.aldebaran.model.enums.FormatField.REP_MAX;
import static apex.stellar.aldebaran.model.enums.FormatField.REST;
import static apex.stellar.aldebaran.model.enums.FormatField.ROTATION;
import static apex.stellar.aldebaran.model.enums.FormatField.ROUNDS;
import static apex.stellar.aldebaran.model.enums.FormatField.TIME_CAP;
import static apex.stellar.aldebaran.model.enums.FormatField.WORK;

import apex.stellar.aldebaran.dto.FormatProfile;
import apex.stellar.aldebaran.exception.InvalidWodException;
import apex.stellar.aldebaran.model.entities.LineRules;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.entities.WodRules;
import apex.stellar.aldebaran.model.enums.FormatField;
import apex.stellar.aldebaran.model.enums.LineLoad;
import apex.stellar.aldebaran.model.enums.LineQuantity;
import apex.stellar.aldebaran.model.enums.LineReps;
import apex.stellar.aldebaran.model.enums.ScoreMode;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The format profiles (lot E, phase 5 bis, {@code docs-private/catalogue-perenne/
 * profils-format-comparaison.md}): what makes sense in each sub-category of WOD, the single source
 * for the write checks (400) and for the editor of Sirius. Conventions of the stored data are kept:
 * a line may copy the WOD's scheme or N in its reps, a WOD may carry its scheme as a label.
 */
public final class FormatProfiles {

  private static final Set<LineQuantity> METCON_QUANTITIES =
      EnumSet.of(
          LineQuantity.REPS, LineQuantity.CALORIES, LineQuantity.DISTANCE, LineQuantity.TIME);
  private static final Set<LineLoad> ANY_LOAD = EnumSet.allOf(LineLoad.class);

  private static final Map<String, FormatProfile> PROFILES = new LinkedHashMap<>();

  static {
    // --- For Time: scored by time, lines written once per round ---
    add(new Spec(WodStructure.ROUNDS, WodType.FOR_TIME, List.of(ScoreType.TIME))
        .required(ROUNDS).allowed(REST, TIME_CAP)
        .lines(LineReps.LINE, METCON_QUANTITIES, ANY_LOAD)
        .team().segments().carried().blocks().cutoff());
    // A max set until a total (T.J.: max thrusters until 100)
    add(new Spec(WodStructure.SINGLE, WodType.FOR_TIME, List.of(ScoreType.TIME))
        .allowed(TIME_CAP)
        .lines(LineReps.LINE, with(METCON_QUANTITIES, LineQuantity.MAX), ANY_LOAD)
        .team().carried().cutoff());
    add(new Spec(WodStructure.SCHEME, WodType.FOR_TIME, List.of(ScoreType.TIME))
        .allowed(REST, TIME_CAP)
        .lines(LineReps.WOD, METCON_QUANTITIES, ANY_LOAD)
        .team().segments().carried().cutoff());
    add(new Spec(WodStructure.CHIPPER, WodType.FOR_TIME, List.of(ScoreType.TIME))
        .allowed(TIME_CAP)
        .lines(LineReps.LINE, METCON_QUANTITIES, ANY_LOAD)
        .team().segments().carried().blocks().cutoff());
    add(new Spec(WodStructure.LADDER, WodType.FOR_TIME, List.of(ScoreType.TIME))
        .allowed(TIME_CAP, LADDER, LADDER_END)
        .lines(LineReps.WOD, METCON_QUANTITIES, ANY_LOAD)
        .team().segments().carried().cutoff());

    // --- AMRAP: a fixed duration, scored by the work done ---
    add(new Spec(WodStructure.ROUNDS, WodType.AMRAP, List.of(ScoreType.REPS, ScoreType.ROUNDS))
        .required(TIME_CAP).allowed(REPS_PER_ROUND)
        .lines(LineReps.LINE, with(METCON_QUANTITIES, LineQuantity.MAX), ANY_LOAD)
        .team().segments().carried().blocks());
    add(new Spec(WodStructure.LADDER, WodType.AMRAP, List.of(ScoreType.REPS))
        .required(TIME_CAP).allowed(LADDER, LADDER_END)
        .lines(LineReps.WOD, METCON_QUANTITIES, ANY_LOAD)
        .team().segments().carried());
    add(new Spec(WodStructure.MAX_REPS, WodType.AMRAP, List.of(ScoreType.REPS))
        .required(ROUNDS).allowed(REST)
        .lines(LineReps.NONE, EnumSet.of(LineQuantity.MAX, LineQuantity.TIME),
            EnumSet.of(LineLoad.FIXED, LineLoad.BODYWEIGHT)));

    // --- EMOM: work on the clock; the duration is the interval times the number of intervals ---
    add(new Spec(WodStructure.EVERY_MINUTE, WodType.EMOM, List.of(ScoreType.NONE, ScoreType.ROUNDS))
        .required(EMOM_ROUNDS).allowed(EMOM_INTERVAL, ROTATION)
        .lines(LineReps.LINE, METCON_QUANTITIES, ANY_LOAD)
        .team().carried());
    add(new Spec(WodStructure.EVERY_X, WodType.EMOM, List.of(ScoreType.NONE, ScoreType.ROUNDS))
        .required(EMOM_INTERVAL, EMOM_ROUNDS).allowed(ROTATION)
        .lines(LineReps.LINE, METCON_QUANTITIES, ANY_LOAD)
        .team().carried());
    add(new Spec(WodStructure.INTERVALS, WodType.EMOM,
            List.of(ScoreType.REPS, ScoreType.CALORIES, ScoreType.DISTANCE, ScoreType.NONE))
        .allowed(WORK, REST, EMOM_ROUNDS, ROTATION)
        .lines(LineReps.LINE, with(METCON_QUANTITIES, LineQuantity.MAX), ANY_LOAD)
        .team().carried());
    // Scored in windows reached, or in total reps (Open 14.2, D252); ROUNDS = rounds of the lines in
    // each window (Open 14.2: two, D253)
    add(new Spec(WodStructure.DEATH_BY, WodType.EMOM,
            List.of(ScoreType.ROUNDS, ScoreType.REPS, ScoreType.NONE))
        .required(LADDER).allowed(EMOM_INTERVAL, EMOM_ROUNDS, ROUNDS)
        .lines(LineReps.WOD, EnumSet.of(LineQuantity.REPS), ANY_LOAD)
        .carried().lineCount(1, 2));

    // --- Tabata: max effort, 20 s / 10 s x 8 or custom ---
    add(new Spec(WodStructure.CLASSIC, WodType.TABATA, List.of(ScoreType.REPS))
        .allowed(WORK, REST, EMOM_ROUNDS)
        .lines(LineReps.NONE, EnumSet.of(LineQuantity.MAX, LineQuantity.CALORIES), ANY_LOAD)
        .team().carried());
    add(new Spec(WodStructure.CUSTOM, WodType.TABATA, List.of(ScoreType.REPS))
        .required(WORK, EMOM_ROUNDS).allowed(REST)
        .lines(LineReps.NONE, EnumSet.of(LineQuantity.MAX, LineQuantity.CALORIES), ANY_LOAD)
        .team().carried());

    // --- For Load: strength, the load is the work (no vest, no buy-in) ---
    add(new Spec(WodStructure.SETS, WodType.FOR_LOAD,
            List.of(ScoreType.WEIGHT, ScoreType.LOAD, ScoreType.NONE))
        .allowed(REST)
        .lines(LineReps.LINE,
            EnumSet.of(LineQuantity.REPS, LineQuantity.MAX, LineQuantity.TIME, LineQuantity.DISTANCE),
            ANY_LOAD));
    add(new Spec(WodStructure.SCHEME, WodType.FOR_LOAD,
            List.of(ScoreType.WEIGHT, ScoreType.LOAD, ScoreType.NONE))
        // A time limit to climb the scheme (Quarterfinals 2022 W4, D253)
        .allowed(REST, TIME_CAP)
        .lines(LineReps.WOD, EnumSet.of(LineQuantity.REPS), EnumSet.of(LineLoad.FIXED, LineLoad.PERCENT))
        // Each member climbs the scheme, the team adds the load lifted (D252)
        .team());
    // An N RM test (one line, N in repMax, WEIGHT), a team max (members' bests, no record), or a total
    // of several maxes (CrossFit Total, LOAD); rest between attempts, often "as needed" (D250)
    add(new Spec(WodStructure.MAX, WodType.FOR_LOAD, List.of(ScoreType.WEIGHT, ScoreType.LOAD))
        .allowed(REP_MAX, TIME_CAP, ATTEMPTS, REST)
        .lines(LineReps.WOD, EnumSet.of(LineQuantity.REPS), EnumSet.noneOf(LineLoad.class))
        .team());
    add(new Spec(WodStructure.COMPLEX, WodType.FOR_LOAD, List.of(ScoreType.WEIGHT, ScoreType.NONE))
        .allowed(TIME_CAP, REST)
        .lines(LineReps.LINE, EnumSet.of(LineQuantity.REPS), EnumSet.of(LineLoad.FIXED, LineLoad.PERCENT))
        .lineCount(2, null));

    // --- For Quality: no ranking ---
    add(new Spec(WodStructure.PRACTICE, WodType.FOR_QUALITY, List.of(ScoreType.NONE))
        .allowed(TIME_CAP)
        .lines(LineReps.LINE,
            EnumSet.of(LineQuantity.REPS, LineQuantity.TIME, LineQuantity.DISTANCE),
            EnumSet.of(LineLoad.FIXED, LineLoad.PERCENT)));
    add(new Spec(WodStructure.MAX, WodType.FOR_QUALITY,
            List.of(ScoreType.TIME, ScoreType.REPS, ScoreType.DISTANCE))
        .allowed(TIME_CAP, ATTEMPTS)
        .lines(LineReps.NONE, EnumSet.of(LineQuantity.MAX, LineQuantity.TIME),
            EnumSet.of(LineLoad.FIXED, LineLoad.BODYWEIGHT))
        // A team max: each member's attempt, the team adds them (yoke distance, D252)
        .team()
        .lineCount(1, 1));
  }

  private FormatProfiles() {}

  /**
   * Every profile, by format then sub-category (keys {@code FOR_TIME:ROUNDS}), for Sirius.
   *
   * @return The profiles.
   */
  public static Map<String, FormatProfile> all() {
    return Collections.unmodifiableMap(PROFILES);
  }

  /**
   * The profile of a format.
   *
   * @param type The format.
   * @param structure The sub-category.
   * @return Its profile, or null if the sub-category does not belong to the format.
   */
  public static @Nullable FormatProfile of(WodType type, @Nullable WodStructure structure) {
    return structure == null ? null : PROFILES.get(type.name() + ":" + structure.name());
  }

  /**
   * Checks a WOD against the profile of its format. A WOD without sub-category (older WODs) is not
   * checked.
   *
   * @param wod The WOD about to be saved, with its lines, blocks and rules.
   * @throws InvalidWodException on the first rule broken.
   */
  public static void check(Wod wod) {
    FormatProfile profile = of(wod.getWodType(), wod.getStructure());
    if (profile == null) {
      return;
    }
    if (!profile.scoreTypes().contains(wod.getScoreType())) {
      throw new InvalidWodException("error.wod.format.score", wod.getScoreType());
    }
    Set<FormatField> filled = filledFields(wod);
    for (FormatField field : profile.requiredFields()) {
      if (!filled.contains(field)) {
        throw new InvalidWodException("error.wod.format.field.required", field);
      }
    }
    for (FormatField field : filled) {
      if (!profile.allowedFields().contains(field)) {
        throw new InvalidWodException("error.wod.format.field.forbidden", field);
      }
    }
    checkScaledFormat(wod, profile);
    WodRules rules = wod.getRules();
    if (wod.getTeamSize() != null && !profile.team()) {
      throw new InvalidWodException("error.wod.format.team");
    }
    if (wod.getCarriedLoad() != null && !profile.carriedLoad()) {
      throw new InvalidWodException("error.wod.format.carried");
    }
    if (!wod.getBlocks().isEmpty() && !profile.blocks()) {
      throw new InvalidWodException("error.wod.format.blocks");
    }
    if (rules.isBlocksRepeat() && wod.getWodType() != WodType.AMRAP) {
      throw new InvalidWodException("error.wod.format.blocks");
    }
    if (rules.getScoreMode() == ScoreMode.SUM_OF_ROUND_TIMES
        && wod.getWodType() != WodType.FOR_TIME) {
      throw new InvalidWodException("error.wod.format.score", rules.getScoreMode());
    }
    if (wod.getStructure() == WodStructure.LADDER
        && wod.getWodType() == WodType.FOR_TIME
        && !filled.contains(LADDER)
        && isBlank(wod.getRepScheme())) {
      throw new InvalidWodException("error.wod.format.field.required", LADDER);
    }
    if (filled.contains(LADDER_END) && !filled.contains(LADDER)) {
      throw new InvalidWodException("error.wod.format.field.required", LADDER);
    }
    int lines = wod.getMovements().size();
    if (wod.getWodType() == WodType.FOR_LOAD && wod.getStructure() == WodStructure.MAX) {
      checkMaxes(wod, lines);
    }
    // Sets of several movements: the best set would mix them, a total (LOAD) or no score (lot E, 4.2)
    if (wod.getWodType() == WodType.FOR_LOAD
        && (wod.getStructure() == WodStructure.SETS || wod.getStructure() == WodStructure.SCHEME)
        && lines > 1
        && wod.getScoreType() == ScoreType.WEIGHT) {
      throw new InvalidWodException("error.wod.format.score", wod.getScoreType());
    }
    if (lines < profile.minLines()) {
      throw new InvalidWodException("error.wod.format.lines.min", profile.minLines());
    }
    if (profile.maxLines() != null && lines > profile.maxLines()) {
      throw new InvalidWodException("error.wod.format.lines.max", profile.maxLines());
    }
    boolean segmentsOk = profile.segments();
    for (WodMovement line : wod.getMovements()) {
      checkLine(wod, profile, line, segmentsOk);
    }
    checkScoreQuantity(wod);
  }

  /**
   * The official Scaled format changes only what the format has (lot E 5.4): rounds where the WOD
   * counts rounds or minutes, a time cap where it takes one, a rep scheme where the reps are the
   * WOD's.
   */
  private static void checkScaledFormat(Wod wod, FormatProfile profile) {
    WodRules rules = wod.getRules();
    Set<FormatField> allowed = profile.allowedFields();
    if (rules.getScaledRounds() != null
        && !allowed.contains(ROUNDS)
        && !allowed.contains(FormatField.EMOM_ROUNDS)) {
      throw new InvalidWodException("error.wod.format.field.forbidden", "SCALED_ROUNDS");
    }
    if (rules.getScaledTimeCapSeconds() != null && !allowed.contains(TIME_CAP)) {
      throw new InvalidWodException("error.wod.format.field.forbidden", "SCALED_TIME_CAP");
    }
    if (!isBlank(rules.getScaledRepScheme()) && profile.lineReps() != LineReps.WOD) {
      throw new InvalidWodException("error.wod.format.field.forbidden", "SCALED_REP_SCHEME");
    }
  }

  /**
   * A calories or distance score needs a line that counts it (lot E 4.3): a line prescribing it, or a
   * movement that measures it (a Tabata row scored in calories). Lines whose movement is not known
   * yet are given the benefit of the doubt.
   */
  private static void checkScoreQuantity(Wod wod) {
    LineQuantity needed =
        wod.getScoreType() == ScoreType.CALORIES
            ? LineQuantity.CALORIES
            : wod.getScoreType() == ScoreType.DISTANCE ? LineQuantity.DISTANCE : null;
    if (needed == null || wod.getMovements().isEmpty()) {
      return;
    }
    for (WodMovement line : wod.getMovements()) {
      if (line.getMovement() == null
          || line.getMovement().getQuantities().contains(needed)
          || quantities(line).contains(needed)) {
        return;
      }
    }
    throw new InvalidWodException("error.wod.format.score", wod.getScoreType());
  }

  private static void checkLine(
      Wod wod, FormatProfile profile, WodMovement line, boolean segmentsOk) {
    int order = line.getOrderIndex() == null ? 0 : line.getOrderIndex();
    if (line.getSegment() != WodMovement.Segment.MAIN && !segmentsOk) {
      throw new InvalidWodException("error.wod.format.segments");
    }
    LineRules rules = line.getRules();
    for (LineQuantity quantity : quantities(line)) {
      boolean copiedReps = quantity == LineQuantity.REPS && profile.lineReps() == LineReps.WOD;
      if (!copiedReps && !profile.quantities().contains(quantity)) {
        throw new InvalidWodException("error.wod.format.line.quantity", order, quantity);
      }
    }
    if (profile.lineReps() == LineReps.NONE && !isBlank(line.getRepsScheme())
        && !isMax(line.getRepsScheme()) && line.getDurationSeconds() == null) {
      throw new InvalidWodException("error.wod.format.line.quantity", order, LineQuantity.REPS);
    }
    Set<LineLoad> loads = loads(line);
    if (loads.size() > 1) {
      throw new InvalidWodException("error.wod.format.line.loads", order);
    }
    for (LineLoad load : loads) {
      if (!profile.loads().contains(load)) {
        throw new InvalidWodException("error.wod.format.line.load", order);
      }
    }
    if (rules.getCutoffSeconds() != null && !profile.cutoff()) {
      throw new InvalidWodException("error.wod.format.cutoff");
    }
    if (wod.getWodType() == WodType.FOR_LOAD && wod.getStructure() == WodStructure.MAX) {
      String reps = line.getRepsScheme();
      boolean fits =
          wod.getRepMax() != null
              ? isBlank(reps) || reps.trim().equals(String.valueOf(wod.getRepMax()))
              : reps != null && reps.trim().matches("\\d+");
      if (line.getSets() != null || !fits) {
        throw new InvalidWodException("error.wod.format.line.reps", order);
      }
    }
  }

  /**
   * For Load › Max: one line is an N RM test (N in {@code repMax}, scored WEIGHT); several lines are
   * a total of maxes (CrossFit Total: each line's N, scored LOAD).
   */
  private static void checkMaxes(Wod wod, int lines) {
    if (lines == 1 && wod.getRepMax() == null && wod.getTeamSize() == null) {
      throw new InvalidWodException("error.wod.format.field.required", REP_MAX);
    }
    ScoreType expected = lines == 1 ? ScoreType.WEIGHT : ScoreType.LOAD;
    if (wod.getScoreType() != expected) {
      throw new InvalidWodException("error.wod.format.score", wod.getScoreType());
    }
  }

  /** The structure fields a WOD fills. */
  static Set<FormatField> filledFields(Wod wod) {
    Set<FormatField> filled = EnumSet.noneOf(FormatField.class);
    WodRules rules = wod.getRules();
    if (wod.getRounds() != null) {
      filled.add(ROUNDS);
    }
    if (wod.getRestSeconds() != null || rules.isRestAsNeeded()) {
      filled.add(REST);
    }
    if (wod.getWorkSeconds() != null) {
      filled.add(WORK);
    }
    if (wod.getTimeCapSeconds() != null || rules.getTimeCapSecondsFemale() != null) {
      filled.add(TIME_CAP);
    }
    if (wod.getEmomInterval() != null) {
      filled.add(EMOM_INTERVAL);
    }
    if (wod.getEmomRounds() != null) {
      filled.add(EMOM_ROUNDS);
    }
    if (wod.getLadderStart() != null || wod.getLadderStep() != null) {
      filled.add(LADDER);
    }
    if (rules.getLadderEnd() != null) {
      filled.add(LADDER_END);
    }
    if (wod.getRepsPerRound() != null || rules.getRepsPerRoundFemale() != null) {
      filled.add(REPS_PER_ROUND);
    }
    if (wod.getRepMax() != null) {
      filled.add(REP_MAX);
    }
    if (rules.getAttemptsPerLift() != null) {
      filled.add(ATTEMPTS);
    }
    if (rules.isRotating()) {
      filled.add(ROTATION);
    }
    return filled;
  }

  /** What a line asks to do. */
  static Set<LineQuantity> quantities(WodMovement line) {
    Set<LineQuantity> quantities = EnumSet.noneOf(LineQuantity.class);
    if (line.getRules().isMaxReps() || isMax(line.getRepsScheme())) {
      quantities.add(LineQuantity.MAX);
    } else if (!isBlank(line.getRepsScheme()) && line.getDurationSeconds() == null) {
      quantities.add(LineQuantity.REPS);
    }
    if (line.getCalories() != null || line.getCaloriesFemale() != null) {
      quantities.add(LineQuantity.CALORIES);
    }
    if (line.getDistance() != null) {
      quantities.add(LineQuantity.DISTANCE);
    }
    if (line.getDurationSeconds() != null) {
      quantities.add(LineQuantity.TIME);
    }
    return quantities;
  }

  /** How a line prescribes its load. */
  static Set<LineLoad> loads(WodMovement line) {
    Set<LineLoad> loads = EnumSet.noneOf(LineLoad.class);
    if (line.getWeight() != null || line.getWeightFemale() != null) {
      loads.add(LineLoad.FIXED);
    }
    if (line.getPercentOfRm() != null) {
      loads.add(LineLoad.PERCENT);
    }
    if (line.getRules().getBodyweightRatio() != null
        || line.getRules().getBodyweightRatioFemale() != null) {
      loads.add(LineLoad.BODYWEIGHT);
    }
    return loads;
  }

  /** "max": the line written as max reps (Sirius, older WODs). */
  private static boolean isMax(@Nullable String reps) {
    return reps != null && reps.trim().equalsIgnoreCase("max");
  }

  private static boolean isBlank(@Nullable String text) {
    return text == null || text.isBlank();
  }

  private static Set<LineQuantity> with(Set<LineQuantity> base, LineQuantity extra) {
    Set<LineQuantity> all = EnumSet.copyOf(base);
    all.add(extra);
    return all;
  }

  private static void add(Spec spec) {
    FormatProfile profile = spec.build();
    PROFILES.put(profile.wodType().name() + ":" + profile.structure().name(), profile);
  }

  /** Builder of a profile, for the table above. */
  private static final class Spec {
    private final WodStructure structure;
    private final WodType type;
    private final List<ScoreType> scoreTypes;
    private final Set<FormatField> required = EnumSet.noneOf(FormatField.class);
    private final Set<FormatField> allowed = EnumSet.noneOf(FormatField.class);
    private LineReps lineReps = LineReps.LINE;
    private Set<LineQuantity> quantities = EnumSet.noneOf(LineQuantity.class);
    private Set<LineLoad> loads = EnumSet.noneOf(LineLoad.class);
    private boolean team;
    private boolean segments;
    private boolean carried;
    private boolean blocks;
    private boolean cutoff;
    private int minLines = 1;
    private @Nullable Integer maxLines;

    Spec(WodStructure structure, WodType type, List<ScoreType> scoreTypes) {
      this.structure = structure;
      this.type = type;
      this.scoreTypes = scoreTypes;
    }

    Spec required(FormatField... fields) {
      required.addAll(List.of(fields));
      allowed.addAll(List.of(fields));
      return this;
    }

    Spec allowed(FormatField... fields) {
      allowed.addAll(List.of(fields));
      return this;
    }

    Spec lines(LineReps reps, Set<LineQuantity> lineQuantities, Set<LineLoad> lineLoads) {
      this.lineReps = reps;
      this.quantities = EnumSet.copyOf(lineQuantities);
      this.loads = lineLoads.isEmpty() ? EnumSet.noneOf(LineLoad.class) : EnumSet.copyOf(lineLoads);
      return this;
    }

    Spec team() {
      team = true;
      return this;
    }

    Spec segments() {
      segments = true;
      return this;
    }


    Spec carried() {
      carried = true;
      return this;
    }

    Spec blocks() {
      blocks = true;
      return this;
    }

    Spec cutoff() {
      cutoff = true;
      return this;
    }

    Spec lineCount(int min, @Nullable Integer max) {
      minLines = min;
      maxLines = max;
      return this;
    }

    FormatProfile build() {
      return new FormatProfile(
          structure, type, List.copyOf(scoreTypes), Set.copyOf(required), Set.copyOf(allowed),
          lineReps, Set.copyOf(quantities), Set.copyOf(loads), team, segments,
          carried, blocks, cutoff, minLines, maxLines);
    }
  }
}
