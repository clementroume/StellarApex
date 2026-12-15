package apex.stellar.aldebaran.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.entities.MovementMuscle.MuscleRole;
import apex.stellar.aldebaran.model.entities.MovementMuscle;
import apex.stellar.aldebaran.model.entities.Muscle;
import apex.stellar.aldebaran.model.entities.PerSet;
import apex.stellar.aldebaran.model.entities.Score;
import apex.stellar.aldebaran.model.entities.ScoreLine;
import apex.stellar.aldebaran.model.entities.ScoreSet;
import apex.stellar.aldebaran.model.entities.SessionBlock.Kind;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.TeamMode;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.WodMovement.Segment;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.enums.Category.Modality;
import apex.stellar.aldebaran.model.enums.Category;
import apex.stellar.aldebaran.model.enums.Division;
import apex.stellar.aldebaran.model.enums.Equipment;
import apex.stellar.aldebaran.model.enums.TimeDomain;
import apex.stellar.aldebaran.model.enums.UncountedReason;
import apex.stellar.aldebaran.model.enums.Unit;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BalanceCalculatorTest {

  private static final LocalDate DAY = LocalDate.of(2026, 11, 10);
  private static final AtomicLong IDS = new AtomicLong(1);

  private static final Muscle QUADS = muscle("Quadriceps");
  private static final Muscle GLUTES = muscle("Glutes");
  private static final Muscle LATS = muscle("Latissimus");
  private static final Muscle ABS = muscle("Abdominals");
  private static final Muscle CHEST = muscle("Pectoralis");

  private static final Movement THRUSTER =
      movement("Thruster", Category.COMPLEXES, new PerSet(10, null, 60, null), QUADS, GLUTES, ABS);
  private static final Movement PULL_UP =
      movement("Pull-up", Category.PULLING, new PerSet(10, null, 60, null), LATS, null, ABS);
  private static final Movement PUSH_UP =
      movement("Push-up", Category.PUSHING, new PerSet(15, null, 60, null), CHEST, null, ABS);
  private static final Movement SQUAT =
      movement("Squat", Category.SQUAT, new PerSet(10, null, 60, null), QUADS, GLUTES, ABS);
  private static final Movement RUNNING =
      movement("Running", Category.CARDIO, new PerSet(null, 800, 240, null), QUADS, null, null);
  private static final Movement LUNGE =
      movement("Lunge", Category.LUNGES, new PerSet(10, 10, 60, null), QUADS, GLUTES, null);
  private static final Movement SHUTTLE =
      movement("Shuttle", Category.CARDIO, new PerSet(30, 450, 240, null), QUADS, null, null);
  private static final Movement BURPEE =
      movement("Burpee", Category.BURPEES, new PerSet(10, null, 60, null), CHEST, QUADS, null);

  private static Muscle muscle(String name) {
    return Muscle.builder().id(IDS.getAndIncrement()).medicalName(name).build();
  }

  private static Movement movement(
      String name, Category category, PerSet perSet, Muscle agonist, Muscle synergist, Muscle stabilizer) {
    Movement m =
        Movement.builder()
            .id(IDS.getAndIncrement())
            .name(name)
            .category(category)
            .perSet(perSet)
            .equipment(new HashSet<>(Set.of(Equipment.BARBELL, Equipment.DUMBBELL)))
            .build();
    m.getTargetedMuscles().add(MovementMuscle.builder().muscle(agonist).role(MuscleRole.AGONIST).build());
    if (synergist != null) {
      m.getTargetedMuscles().add(MovementMuscle.builder().muscle(synergist).role(MuscleRole.SYNERGIST).build());
    }
    if (stabilizer != null) {
      m.getTargetedMuscles().add(MovementMuscle.builder().muscle(stabilizer).role(MuscleRole.STABILIZER).build());
    }
    return m;
  }

  private static Wod wod(WodType type, ScoreType scoreType) {
    return Wod.builder().id(IDS.getAndIncrement()).title("W").wodType(type).scoreType(scoreType).build();
  }

  private static WodMovement line(Wod wod, Movement movement, String scheme) {
    WodMovement line =
        WodMovement.builder()
            .id(IDS.getAndIncrement())
            .wod(wod)
            .movement(movement)
            .orderIndex(wod.getMovements().size() + 1)
            .repsScheme(scheme)
            .build();
    wod.getMovements().add(line);
    return line;
  }

  private static WeekTotals totals(Wod wod, Score score) {
    return totals(new Workout(wod, score, DAY, null, null, 0));
  }

  private static WeekTotals totals(Workout workout) {
    WeekTotals totals = new WeekTotals();
    BalanceCalculator.add(workout, BalanceCalculator.NearRecord.NEVER, totals);
    return totals;
  }

  private static double moving(WeekTotals totals, Muscle muscle) {
    WeekTotals.MuscleSets sets = totals.muscles().get(muscle.getId());
    return sets == null ? 0 : sets.moving();
  }

  private static double holding(WeekTotals totals, Muscle muscle) {
    WeekTotals.MuscleSets sets = totals.muscles().get(muscle.getId());
    return sets == null ? 0 : sets.holding();
  }

  private static Score timed(int seconds) {
    return Score.builder().date(DAY).timeSeconds(seconds).build();
  }

  @Test
  @DisplayName("Fran: 21-15-9 summed, agonists 1, synergists 0.5, stabilizers in holding, 5 min = short")
  void fran() {
    Wod fran = wod(WodType.FOR_TIME, ScoreType.TIME);
    line(fran, THRUSTER, "21-15-9");
    line(fran, PULL_UP, "21-15-9");

    WeekTotals totals = totals(fran, timed(300));

    assertThat(moving(totals, QUADS)).isCloseTo(4.5, within(1e-9));
    assertThat(moving(totals, GLUTES)).isCloseTo(2.25, within(1e-9));
    assertThat(moving(totals, LATS)).isCloseTo(4.5, within(1e-9));
    assertThat(holding(totals, ABS)).isCloseTo(9, within(1e-9));
    assertThat(totals.totalSets()).isCloseTo(9, within(1e-9));
    assertThat(totals.modalities()).containsEntry(Modality.WEIGHTLIFTING, 4.5).containsEntry(Modality.GYMNASTICS, 4.5);
    assertThat(totals.seconds()).containsEntry(TimeDomain.SHORT, 300);
    assertThat(totals.lifts()).isEmpty();
  }

  @Test
  @DisplayName("Cindy: the AMRAP score is unrolled in line order, whole rounds then the remainder")
  void cindy() {
    Wod cindy = wod(WodType.AMRAP, ScoreType.REPS);
    cindy.setTimeCapSeconds(1200);
    cindy.setRepsPerRound(30);
    line(cindy, PULL_UP, "5");
    line(cindy, PUSH_UP, "10");
    line(cindy, SQUAT, "15");
    // 20 rounds + 8 reps: 5 pull-ups and 3 push-ups
    Score score = Score.builder().date(DAY).reps(608).build();

    WeekTotals totals = totals(cindy, score);

    assertThat(moving(totals, LATS)).isCloseTo(105 / 10.0, within(1e-9));
    assertThat(moving(totals, CHEST)).isCloseTo(203 / 15.0, within(1e-9));
    assertThat(totals.seconds()).containsEntry(TimeDomain.MEDIUM, 1200);
  }

  @Test
  @DisplayName("An AMRAP checked without a score: one set per minute, shared by the lines' value in a round")
  void amrapWithoutScore() {
    Wod cindy = wod(WodType.AMRAP, ScoreType.REPS);
    cindy.setTimeCapSeconds(1200);
    line(cindy, PULL_UP, "5");
    line(cindy, PUSH_UP, "10");
    line(cindy, SQUAT, "15");

    WeekTotals totals = totals(new Workout(cindy, null, DAY, Kind.WOD, null, 0));

    // A round is worth 0.5 + 0.667 + 1.5 sets; 20 minutes = 20 sets in that proportion
    assertThat(totals.totalSets()).isCloseTo(20, within(1e-9));
    assertThat(moving(totals, LATS)).isCloseTo(20 * 0.5 / (0.5 + 10 / 15.0 + 1.5), within(1e-9));
  }

  @Test
  @DisplayName("Chelsea: an EMOM scored in rounds counts the rounds done, in intervals")
  void chelsea() {
    Wod chelsea = wod(WodType.EMOM, ScoreType.ROUNDS);
    chelsea.setStructure(WodStructure.EVERY_MINUTE);
    chelsea.setEmomInterval(60);
    chelsea.setEmomRounds(30);
    line(chelsea, PULL_UP, "5");
    line(chelsea, PUSH_UP, "10");
    line(chelsea, SQUAT, "15");

    WeekTotals totals = totals(chelsea, Score.builder().date(DAY).rounds(25).build());

    assertThat(moving(totals, LATS)).isCloseTo(12.5, within(1e-9));
    assertThat(totals.seconds()).containsEntry(TimeDomain.INTERVALS, 1500);
  }

  @Test
  @DisplayName("Tabata and EMOM intervals read their rounds in emomRounds")
  void intervalRounds() {
    Wod tabata = wod(WodType.TABATA, ScoreType.REPS);
    tabata.setStructure(WodStructure.CUSTOM);
    tabata.setWorkSeconds(40);
    tabata.setRestSeconds(20);
    tabata.setEmomRounds(10);
    line(tabata, PULL_UP, "max");
    assertThat(totals(tabata, Score.builder().date(DAY).reps(100).build()).seconds())
        .containsEntry(TimeDomain.INTERVALS, 600);

    Wod intervals = wod(WodType.EMOM, ScoreType.NONE);
    intervals.setStructure(WodStructure.INTERVALS);
    intervals.setWorkSeconds(300);
    intervals.setRestSeconds(60);
    intervals.setEmomRounds(5);
    line(intervals, BURPEE, "10");
    assertThat(totals(intervals, Score.builder().date(DAY).build()).seconds())
        .containsEntry(TimeDomain.INTERVALS, 1800);
  }

  @Test
  @DisplayName("Distances per round: each round runs its own distance (200-400-600 m over 3 rounds)")
  void distanceScheme() {
    Wod run = wod(WodType.FOR_TIME, ScoreType.TIME);
    run.setRounds(3);
    WodMovement line = line(run, RUNNING, "");
    line.setDistance(200.0);
    line.setDistanceUnit(Unit.METERS);
    line.getRules().setDistanceScheme("200-400-600");

    WeekTotals totals = totals(run, timed(600));

    assertThat(totals.modalities().get(Modality.MONOSTRUCTURAL)).isCloseTo(1200 / 800.0, within(1e-9));
  }

  @Test
  @DisplayName("EMOM in rotation: each station in 1/N of the minutes (Pausanias, 10.4)")
  void rotation() {
    Wod emom = wod(WodType.EMOM, ScoreType.NONE);
    emom.setStructure(WodStructure.EVERY_MINUTE);
    emom.setEmomInterval(60);
    emom.setEmomRounds(30);
    emom.getRules().setRotating(true);
    line(emom, PULL_UP, "10");
    line(emom, PUSH_UP, "10");
    line(emom, SQUAT, "10");

    WeekTotals totals = totals(emom, Score.builder().date(DAY).build());

    // 10 minutes of 10 pull-ups each, not 30
    assertThat(moving(totals, LATS)).isCloseTo(totalsWithout(emom), within(1e-9));
    assertThat(totals.seconds()).containsEntry(TimeDomain.INTERVALS, 1800);
  }

  /** A third of the same EMOM's lats volume without rotation. */
  private double totalsWithout(Wod emom) {
    emom.getRules().setRotating(false);
    double all = moving(totals(emom, Score.builder().date(DAY).build()), LATS);
    emom.getRules().setRotating(true);
    return all / 3;
  }

  @Test
  @DisplayName("Murph: miles converted to metres, a run set is 800 m; buy-in and cash-out counted once")
  void murph() {
    Wod murph = wod(WodType.FOR_TIME, ScoreType.TIME);
    murph.setRounds(1);
    WodMovement in = line(murph, RUNNING, "");
    in.setDistance(1.0);
    in.setDistanceUnit(Unit.MILES);
    in.setSegment(Segment.BUY_IN);
    line(murph, PULL_UP, "100");
    WodMovement out = line(murph, RUNNING, "");
    out.setDistance(1.0);
    out.setDistanceUnit(Unit.MILES);
    out.setSegment(Segment.BUY_OUT);

    WeekTotals totals = totals(murph, timed(2700));

    assertThat(totals.modalities().get(Modality.MONOSTRUCTURAL)).isCloseTo(2 * 1609.344 / 800, within(1e-9));
    assertThat(totals.seconds()).containsEntry(TimeDomain.LONG, 2700);
  }

  @Test
  @DisplayName("Open 16.1: a distance line is worth the rest of the round in the unroll")
  void distanceLineInAmrap() {
    Wod open = wod(WodType.AMRAP, ScoreType.REPS);
    open.setTimeCapSeconds(1200);
    open.setRepsPerRound(26);
    WodMovement lunge = line(open, LUNGE, "");
    lunge.setDistance(25.0);
    lunge.setDistanceUnit(Unit.FEET);
    line(open, BURPEE, "8");
    WodMovement again = line(open, LUNGE, "");
    again.setDistance(25.0);
    again.setDistanceUnit(Unit.FEET);
    line(open, PULL_UP, "8");
    // Two rounds and the first lunges: 2 x 26 + 5
    WeekTotals totals = totals(open, Score.builder().date(DAY).reps(57).build());

    assertThat(moving(totals, LATS)).isCloseTo(1.6, within(1e-9));
    double lungeSets = 5 * 25 * 0.3048 / 10;
    assertThat(totals.modalities().get(Modality.GYMNASTICS)).isCloseTo(lungeSets + 1.6 + 1.6, within(1e-9));
  }

  @Test
  @DisplayName("A team line is split by the smaller of the team size and the members (a mirror does a share)")
  void team() {
    Wod partner = wod(WodType.FOR_TIME, ScoreType.TIME);
    partner.setTeamSize(2);
    partner.setTeamMode(TeamMode.YOU_GO_I_GO);
    line(partner, PULL_UP, "100");

    assertThat(moving(totals(new Workout(partner, timed(600), DAY, null, null, 3)), LATS))
        .isCloseTo(5, within(1e-9));
    assertThat(totals(new Workout(partner, timed(600), DAY, null, null, 2)).seconds())
        .containsEntry(TimeDomain.INTERVALS, 600);
  }

  @Test
  @DisplayName("Skill and Accessory blocks count no minutes")
  void skillBlockNoMinutes() {
    Wod skill = wod(WodType.FOR_TIME, ScoreType.TIME);
    line(skill, PULL_UP, "30");
    assertThat(totals(new Workout(skill, timed(400), DAY, Kind.SKILL, null, 0)).seconds()).isEmpty();
  }

  @Test
  @DisplayName("Strength: completed sets without warm-up, 1 to 5 reps worth half, one share per lift, near the record")
  void strengthSets() {
    Wod squat = wod(WodType.FOR_LOAD, ScoreType.WEIGHT);
    WodMovement back = line(squat, SQUAT, "5 x 5");
    back.getEquipment().add("BARBELL");
    List<ScoreSet> sets = new ArrayList<>();
    sets.add(ScoreSet.builder().wodMovement(back).reps(5).weightKg(40.0).build());
    for (int i = 0; i < 5; i++) {
      sets.add(ScoreSet.builder().wodMovement(back).reps(5).weightKg(100.0).build());
    }
    sets.add(ScoreSet.builder().wodMovement(back).reps(5).weightKg(100.0).completed(false).build());
    Score score = Score.builder().date(DAY).maxWeightKg(100.0).sets(sets).build();

    WeekTotals totals = new WeekTotals();
    BalanceCalculator.add(
        new Workout(squat, score, DAY, null, null, 0), (m, key, day, load) -> load >= 100, totals);

    assertThat(moving(totals, QUADS)).isCloseTo(2.5, within(1e-9));
    assertThat(totals.lifts()).containsOnlyKeys("Squat");
    assertThat(totals.lifts().get("Squat").sets()).isCloseTo(2.5, within(1e-9));
    assertThat(totals.lifts().get("Squat").nearRecord()).isTrue();
    assertThat(totals.seconds()).isEmpty();
  }

  @Test
  @DisplayName("Strength without sets: the prescription, the prescribed percentage for near the record")
  void strengthPrescribed() {
    Wod squat = wod(WodType.FOR_LOAD, ScoreType.WEIGHT);
    WodMovement back = line(squat, SQUAT, "8");
    back.setSets(4);
    back.setPercentOfRm(85.0);

    WeekTotals totals = totals(new Workout(squat, null, DAY, null, null, 0));

    assertThat(totals.lifts().get("Squat").sets()).isCloseTo(4, within(1e-9));
    assertThat(totals.lifts().get("Squat").nearRecord()).isTrue();
  }

  @Test
  @DisplayName("A complex: each set is a round, its reps summed, each muscle at its strongest role")
  void complex() {
    Wod complex = wod(WodType.FOR_LOAD, ScoreType.WEIGHT);
    WodMovement first = line(complex, THRUSTER, "1");
    first.setComplexGroup(1);
    line(complex, PULL_UP, "1").setComplexGroup(1);
    Score score =
        Score.builder()
            .date(DAY)
            .sets(new ArrayList<>(List.of(
                ScoreSet.builder().wodMovement(first).reps(1).weightKg(60.0).build(),
                ScoreSet.builder().wodMovement(first).reps(1).weightKg(60.0).build())))
            .build();

    WeekTotals totals = totals(complex, score);

    // Two rounds of 2 reps: half a set each
    assertThat(moving(totals, QUADS)).isCloseTo(1, within(1e-9));
    assertThat(moving(totals, LATS)).isCloseTo(1, within(1e-9));
    assertThat(holding(totals, ABS)).isCloseTo(1, within(1e-9));
    assertThat(totals.lifts()).containsOnlyKeys("Thruster + Pull-up");
  }

  @Test
  @DisplayName("Sets come before the format: an EMOM with sets is strength, without minutes")
  void emomWithSetsIsStrength() {
    Wod emom = wod(WodType.EMOM, ScoreType.NONE);
    emom.setEmomRounds(10);
    WodMovement squat = line(emom, SQUAT, "2");
    Score score =
        Score.builder().date(DAY).sets(new ArrayList<>(List.of(ScoreSet.builder().wodMovement(squat).reps(2).weightKg(80.0).build()))).build();

    WeekTotals totals = totals(emom, score);

    assertThat(totals.lifts()).containsKey("Squat");
    assertThat(totals.seconds()).isEmpty();
  }

  @Test
  @DisplayName("Unreadable lines count 0; max lines share the score")
  void maxAndUnreadable() {
    Wod lynne = wod(WodType.AMRAP, ScoreType.REPS);
    line(lynne, PULL_UP, "max");
    line(lynne, PUSH_UP, "max");
    line(lynne, SQUAT, "beaucoup");

    WeekTotals totals = totals(lynne, Score.builder().date(DAY).reps(60).build());

    assertThat(moving(totals, LATS)).isCloseTo(3, within(1e-9));
    assertThat(moving(totals, CHEST)).isCloseTo(2, within(1e-9));
    assertThat(moving(totals, GLUTES)).isZero();
  }

  @Test
  @DisplayName("Contract for lot D': done or prescribed, the vector of several sessions is the sum of theirs")
  void vectorIsLinear() {
    Wod fran = wod(WodType.FOR_TIME, ScoreType.TIME);
    line(fran, THRUSTER, "21-15-9");
    line(fran, PULL_UP, "21-15-9");
    Wod squat = wod(WodType.FOR_LOAD, ScoreType.WEIGHT);
    line(squat, SQUAT, "5 x 5");
    // A prescription: no score
    Workout done = new Workout(fran, timed(300), DAY, null, null, 0);
    Workout prescribed = new Workout(squat, null, DAY.plusDays(2), null, null, 0);

    WeekTotals together =
        BalanceCalculator.vectorOf(List.of(done, prescribed), BalanceCalculator.NearRecord.NEVER);
    WeekTotals summed =
        BalanceCalculator.sum(
            List.of(
                BalanceCalculator.vectorOf(List.of(done), BalanceCalculator.NearRecord.NEVER),
                BalanceCalculator.vectorOf(List.of(prescribed), BalanceCalculator.NearRecord.NEVER)));

    assertThat(summed.totalSets()).isCloseTo(together.totalSets(), within(1e-9));
    assertThat(moving(summed, QUADS)).isCloseTo(moving(together, QUADS), within(1e-9));
    assertThat(holding(summed, ABS)).isCloseTo(holding(together, ABS), within(1e-9));
    assertThat(summed.modalities()).isEqualTo(together.modalities());
    assertThat(summed.seconds()).isEqualTo(together.seconds());
    assertThat(summed.lifts().keySet()).isEqualTo(together.lifts().keySet());
    // The prescribed 5 x 5 counts: five half sets
    assertThat(together.lifts().get("Squat").sets()).isCloseTo(2.5, within(1e-9));
  }

  @Test
  @DisplayName("D121: the six written forms read, anything else does not; a blank text is not judged")
  void readableText() {
    Wod metcon = wod(WodType.FOR_TIME, ScoreType.TIME);
    for (String text : List.of("21", "21-15-9", "max", "1 min", "3-6-9-...", "5 x 5", "8 x 20 s", "  ")) {
      assertThat(BalanceCalculator.readableText(metcon, text)).as(text).isTrue();
    }
    assertThat(BalanceCalculator.readableText(metcon, null)).isTrue();
    for (String text : List.of("10 each side", "AMRAP", "21/15/9", "2 rounds")) {
      assertThat(BalanceCalculator.readableText(metcon, text)).as(text).isFalse();
    }
  }

  @Test
  @DisplayName("D121: the form judges a text as its WOD counts it (strength reps, N RM, Death by ladder)")
  void readableTextInContext() {
    Wod strength = wod(WodType.FOR_LOAD, ScoreType.WEIGHT);
    assertThat(BalanceCalculator.readableText(strength, "5 x 5")).isTrue();
    assertThat(BalanceCalculator.readableText(strength, "1 min")).isTrue(); // a hold counts its sets
    assertThat(BalanceCalculator.readableText(strength, "10 each side")).isFalse();
    assertThat(BalanceCalculator.readableText(strength, "5RM")).isFalse();
    strength.setRepMax(5);
    assertThat(BalanceCalculator.readableText(strength, "5RM")).isTrue();
    Wod deathBy = wod(WodType.EMOM, ScoreType.ROUNDS);
    assertThat(BalanceCalculator.readableText(deathBy, "+1 each minute")).isFalse();
    deathBy.setLadderStart(1);
    assertThat(BalanceCalculator.readableText(deathBy, "+1 each minute")).isTrue();
  }

  @Test
  @DisplayName("Admin control: an unreadable line, a unit without set value, strength judged as it counts")
  void uncounted() {
    Wod metcon = wod(WodType.FOR_TIME, ScoreType.TIME);
    WodMovement fine = line(metcon, THRUSTER, "21-15-9");
    WodMovement unreadable = line(metcon, PULL_UP, "10 each side");
    WodMovement noCalories = line(metcon, RUNNING, null);
    noCalories.setCalories(20);
    WodMovement nothing = line(metcon, BURPEE, null);
    assertThat(BalanceCalculator.uncounted(metcon, fine)).isNull();
    assertThat(BalanceCalculator.uncounted(metcon, unreadable)).isEqualTo(UncountedReason.UNREADABLE);
    assertThat(BalanceCalculator.uncounted(metcon, noCalories)).isEqualTo(UncountedReason.NO_SET_VALUE);
    assertThat(BalanceCalculator.uncounted(metcon, nothing)).isEqualTo(UncountedReason.UNREADABLE);

    Wod deathBy = wod(WodType.EMOM, ScoreType.ROUNDS);
    deathBy.setLadderStart(1);
    assertThat(BalanceCalculator.uncounted(deathBy, line(deathBy, BURPEE, null))).isNull();

    Wod strength = wod(WodType.FOR_LOAD, ScoreType.WEIGHT);
    assertThat(BalanceCalculator.uncounted(strength, line(strength, RUNNING, "5 x 5"))).isNull();
    assertThat(BalanceCalculator.uncounted(strength, line(strength, SQUAT, "10 each side"))).isEqualTo(UncountedReason.UNREADABLE);
    assertThat(BalanceCalculator.uncounted(strength, line(strength, SQUAT, "1 min"))).isNull();
    Wod fiveRm = wod(WodType.FOR_LOAD, ScoreType.WEIGHT);
    fiveRm.setRepMax(5);
    assertThat(BalanceCalculator.uncounted(fiveRm, line(fiveRm, SQUAT, "5RM"))).isNull();
  }

  @Test
  @DisplayName("A Death by scored in reps reaches the windows its reps cover, each window its rounds times (D253)")
  void deathByWindows() {
    Wod deathBy = wod(WodType.EMOM, ScoreType.REPS);
    deathBy.setStructure(WodStructure.DEATH_BY);
    deathBy.setLadderStart(10);
    deathBy.setLadderStep(2);
    line(deathBy, BURPEE, null);
    line(deathBy, SQUAT, null);
    // One round per window: 20, 24, 28 reps
    assertThat(MetconVolume.deathByWindows(deathBy, 44)).isEqualTo(2);
    // Two rounds per window (Open 14.2): 40, 48, then the third started
    deathBy.setRounds(2);
    assertThat(MetconVolume.deathByWindows(deathBy, 100)).isEqualTo(3);
    assertThat(MetconVolume.deathByWindows(deathBy, 40)).isEqualTo(1);
    // The window only started counts the reps done, never its whole rung: 100 reps, not 144
    Score hundred = new Score();
    hundred.setReps(100);
    Score full = new Score();
    full.setReps(144);
    double done = MetconVolume.sets(deathBy, hundred, null).values().stream().mapToDouble(Double::doubleValue).sum();
    double whole = MetconVolume.sets(deathBy, full, null).values().stream().mapToDouble(Double::doubleValue).sum();
    assertThat(done).isCloseTo(whole * 100 / 144, within(1e-6));
  }

  @Test
  @DisplayName("A line without position goes last instead of failing the week")
  void lineWithoutPosition() {
    Wod strength = wod(WodType.FOR_LOAD, ScoreType.WEIGHT);
    line(strength, SQUAT, "5 x 5").setOrderIndex(null);
    line(strength, THRUSTER, "3 x 3");
    WeekTotals totals = totals(new Workout(strength, null, DAY, null, null, 0));
    assertThat(totals.lifts()).containsKeys("Squat", "Thruster");
  }

  @Test
  @DisplayName("Shuttle runs: 30 reps of the usual 15 m out and back per set, a longer course in proportion")
  void shuttleLength() {
    Wod usual = wod(WodType.FOR_TIME, ScoreType.TIME);
    WodMovement standard = line(usual, SHUTTLE, "30");
    standard.setLength(7.5);
    standard.setLengthUnit(Unit.METERS);
    assertThat(totals(usual, timed(240)).totalSets()).isCloseTo(1.0, within(1e-9));

    Wod longer = wod(WodType.FOR_TIME, ScoreType.TIME);
    WodMovement fifty = line(longer, SHUTTLE, "30");
    fifty.setLength(50.0);
    fifty.setLengthUnit(Unit.METERS);
    // 30 x 100 m = 3000 m of shuttles: 3000 / 450
    assertThat(totals(longer, timed(900)).totalSets()).isCloseTo(3000.0 / 450, within(1e-9));

    Wod noLength = wod(WodType.FOR_TIME, ScoreType.TIME);
    line(noLength, SHUTTLE, "30");
    assertThat(totals(noLength, timed(240)).totalSets()).isCloseTo(1.0, within(1e-9));
  }

  // --- Lot S: the lines as done (D148) ---

  private static ScoreLine changed(WodMovement line, Movement movement, String reps) {
    return ScoreLine.builder().wodMovement(line).movement(movement).repsScheme(reps).build();
  }

  @Test
  @DisplayName("Lot S: a substitute counts with its own muscles, reduced reps with their own volume")
  void substitution() {
    Wod fran = wod(WodType.FOR_TIME, ScoreType.TIME);
    line(fran, THRUSTER, "21-15-9");
    WodMovement pullUps = line(fran, PULL_UP, "21-15-9");
    Score score = timed(400);
    score.getLines().add(changed(pullUps, PUSH_UP, "15-12-9"));

    WeekTotals totals = totals(fran, score);

    // 36 push-ups at 15 a set, no pull-up at all
    assertThat(moving(totals, CHEST)).isCloseTo(36 / 15.0, within(1e-9));
    assertThat(moving(totals, LATS)).isZero();
    assertThat(moving(totals, QUADS)).isCloseTo(4.5, within(1e-9));
  }

  @Test
  @DisplayName("Lot S: reps counted on max lines replace the equal shares (D147)")
  void maxCounts() {
    Wod lynne = wod(WodType.AMRAP, ScoreType.REPS);
    WodMovement pullUps = line(lynne, PULL_UP, "max");
    line(lynne, PUSH_UP, "max");
    Score score = Score.builder().date(DAY).reps(60).build();
    score.getLines().add(changed(pullUps, PULL_UP, "40"));

    WeekTotals totals = totals(lynne, score);

    // 40 pull-ups counted, the 20 reps left for the push-ups
    assertThat(moving(totals, LATS)).isCloseTo(4, within(1e-9));
    assertThat(moving(totals, CHEST)).isCloseTo(20 / 15.0, within(1e-9));
  }

  @Test
  @DisplayName("Lot S: each line counts its own sets (D122 rule 4 lifted)")
  void setsPerLine() {
    Wod total = wod(WodType.FOR_LOAD, ScoreType.LOAD);
    WodMovement squat = line(total, SQUAT, "1");
    WodMovement press = line(total, PUSH_UP, "1");
    Score score =
        Score.builder()
            .date(DAY)
            .sets(
                new ArrayList<>(
                    List.of(
                        ScoreSet.builder().wodMovement(squat).reps(1).weightKg(120.0).build(),
                        ScoreSet.builder().wodMovement(squat).reps(1).weightKg(130.0).build(),
                        ScoreSet.builder().wodMovement(press).reps(1).weightKg(60.0).build())))
            .build();

    WeekTotals totals = new WeekTotals();
    BalanceCalculator.add(
        new Workout(total, score, DAY, null, null, 0),
        (m, key, day, load) -> m == SQUAT && load >= 130,
        totals);

    assertThat(totals.lifts().get("Squat").sets()).isCloseTo(1, within(1e-9));
    assertThat(totals.lifts().get("Squat").nearRecord()).isTrue();
    assertThat(totals.lifts().get("Push-up").sets()).isCloseTo(0.5, within(1e-9));
    assertThat(totals.lifts().get("Push-up").nearRecord()).isFalse();
  }

  @Test
  @DisplayName("Lot S: a line in calories counts on its men's value (D151)")
  void caloriesOnMensValue() {
    Movement rower = movement("Rowing", Category.CARDIO, new PerSet(null, 1000, 240, 80), QUADS, null, null);
    Wod row = wod(WodType.FOR_TIME, ScoreType.TIME);
    WodMovement line = line(row, rower, null);
    line.setCalories(40);
    line.setCaloriesFemale(28);

    WeekTotals men = totals(new Workout(row, timed(180), DAY, null, Division.MEN, 0));
    WeekTotals women = totals(new Workout(row, timed(200), DAY, null, Division.WOMEN, 0));

    assertThat(moving(men, QUADS)).isCloseTo(0.5, within(1e-9));
    assertThat(moving(women, QUADS)).isCloseTo(0.5, within(1e-9));
  }


  // --- WOD model of lot E (D198) ---

  @Test
  @DisplayName("Lot E: For Quality \"5 x 5\" reads the line's sets, never the WOD's text")
  void forQualityLineSets() {
    Wod skill = wod(WodType.FOR_QUALITY, ScoreType.NONE);
    skill.setRepScheme("5x5");
    line(skill, PULL_UP, "5").setSets(5);

    assertThat(moving(totals(skill, null), LATS)).isCloseTo(2.5, within(1e-9));
  }

  @Test
  @DisplayName("Lot E: a line of a block repeats the block's rounds")
  void blockRounds() {
    Wod blocks = wod(WodType.FOR_TIME, ScoreType.TIME);
    line(blocks, PULL_UP, "10").getRules().setBlockIndex(1);
    line(blocks, PUSH_UP, "15").getRules().setBlockIndex(2);
    blocks.getBlocks().add(apex.stellar.aldebaran.model.entities.WodBlock.builder().blockIndex(1).rounds(3).build());
    blocks.getBlocks().add(apex.stellar.aldebaran.model.entities.WodBlock.builder().blockIndex(2).build());

    WeekTotals totals = totals(blocks, timed(600));

    assertThat(moving(totals, LATS)).isCloseTo(3, within(1e-9));
    assertThat(moving(totals, CHEST)).isCloseTo(1, within(1e-9));
  }

  @Test
  @DisplayName("Lot E: an AMRAP of repeated blocks unrolls the score through the blocks")
  void repeatedBlocksUnrolled() {
    Wod tiers = wod(WodType.AMRAP, ScoreType.REPS);
    tiers.setTimeCapSeconds(1200);
    tiers.getRules().setBlocksRepeat(true);
    line(tiers, PULL_UP, "10").getRules().setBlockIndex(1);
    line(tiers, PUSH_UP, "15").getRules().setBlockIndex(2);
    tiers.getBlocks().add(apex.stellar.aldebaran.model.entities.WodBlock.builder().blockIndex(1).rounds(2).build());
    tiers.getBlocks().add(apex.stellar.aldebaran.model.entities.WodBlock.builder().blockIndex(2).build());

    // 20 pull-ups, 15 push-ups, then 20 pull-ups again and 5 push-ups
    WeekTotals totals = totals(tiers, Score.builder().date(DAY).reps(60).build());

    assertThat(moving(totals, LATS)).isCloseTo(4, within(1e-9));
    assertThat(moving(totals, CHEST)).isCloseTo(20.0 / 15, within(1e-9));
  }

  @Test
  @DisplayName("Lot E: the Hold line of a partner WOD counts no volume")
  void partnerHoldNotCounted() {
    Wod partner = wod(WodType.FOR_TIME, ScoreType.TIME);
    line(partner, PULL_UP, "20").getRules().setPartnerHoldLine(2);
    line(partner, PUSH_UP, "1 min");

    WeekTotals totals = totals(partner, timed(300));

    assertThat(moving(totals, LATS)).isCloseTo(2, within(1e-9));
    assertThat(moving(totals, CHEST)).isZero();
  }

  @Test
  @DisplayName("Lot E: a relay group's line is the group's part of the team; a line for the other sex counts 0")
  void relayGroups() {
    Wod relay = wod(WodType.FOR_TIME, ScoreType.TIME);
    relay.setTeamSize(4);
    relay.getTeamGroups().add(apex.stellar.aldebaran.model.entities.WodTeamGroup.builder().groupIndex(1).size(2).build());
    relay.getTeamGroups().add(apex.stellar.aldebaran.model.entities.WodTeamGroup.builder().groupIndex(2).size(2).build());
    WodMovement pulls = line(relay, PULL_UP, "20");
    pulls.setTeamSplit(WodMovement.TeamSplit.EACH);
    pulls.getRules().setGroupIndex(1);
    WodMovement push = line(relay, PUSH_UP, "30");
    push.setTeamSplit(WodMovement.TeamSplit.EACH);
    push.getRules().setPerformedBy(apex.stellar.aldebaran.model.enums.PerformedBy.WOMEN);

    WeekTotals totals = totals(new Workout(relay, timed(600), DAY, null, Division.MEN, 4));

    assertThat(moving(totals, LATS)).isCloseTo(1, within(1e-9));
    assertThat(moving(totals, CHEST)).isZero();
  }

  @Test
  @DisplayName("Lot E: a line carrying the WOD's load is loaded, unless the score left it aside")
  void carriedLoad() {
    Wod murph = wod(WodType.FOR_TIME, ScoreType.TIME);
    murph.setCarriedLoad(20.0);
    line(murph, PULL_UP, "100").getRules().setCarriesLoad(true);

    WeekTotals vest = totals(murph, timed(2700));
    Score without = timed(2400);
    without.setWithoutCarriedLoad(true);
    WeekTotals none = totals(murph, without);

    assertThat(vest.modalities()).containsKey(Modality.WEIGHTLIFTING).doesNotContainKey(Modality.GYMNASTICS);
    assertThat(none.modalities()).containsKey(Modality.GYMNASTICS).doesNotContainKey(Modality.WEIGHTLIFTING);
  }

  // --- Lines the control listed (lot E fields the balance did not read) ---

  @Test
  @DisplayName("A For Time scheme written once on the WOD is read by its lines without text (Open 14.5)")
  void sharedScheme() {
    Wod open = wod(WodType.FOR_TIME, ScoreType.TIME);
    open.setStructure(WodStructure.SCHEME);
    open.setRepScheme("21-15-9");
    WodMovement thrusters = line(open, THRUSTER, null);
    line(open, PULL_UP, "");

    WeekTotals totals = totals(open, timed(300));

    assertThat(moving(totals, QUADS)).isCloseTo(4.5, within(1e-9));
    assertThat(moving(totals, LATS)).isCloseTo(4.5, within(1e-9));
    assertThat(BalanceCalculator.uncounted(open, thrusters)).isNull();
  }

  @Test
  @DisplayName("The editor's \"Max\" box reads as max: the score's reps beyond the other lines (Open 12.2)")
  void maxBox() {
    Wod ladder = wod(WodType.AMRAP, ScoreType.REPS);
    ladder.setTimeCapSeconds(600);
    WodMovement last = line(ladder, THRUSTER, null);
    last.getRules().setMaxReps(true);

    WeekTotals totals = totals(ladder, Score.builder().date(DAY).reps(40).build());

    assertThat(moving(totals, QUADS)).isCloseTo(4, within(1e-9));
    assertThat(BalanceCalculator.uncounted(ladder, last)).isNull();
  }

  @Test
  @DisplayName("Control: a Tabata line without text counts its work time, a partner's hold no volume (D198)")
  void controlFalsePositives() {
    Wod tabata = wod(WodType.TABATA, ScoreType.REPS);
    assertThat(BalanceCalculator.uncounted(tabata, line(tabata, PULL_UP, null))).isNull();

    Movement hold = movement("Hold", Category.CARRY, new PerSet(null, null, null, null), ABS, null, null);
    Wod partner = wod(WodType.FOR_TIME, ScoreType.TIME);
    line(partner, PULL_UP, "20").getRules().setPartnerHoldLine(2);
    WodMovement held = line(partner, hold, null);
    WodMovement loose = line(partner, hold, null);
    assertThat(BalanceCalculator.uncounted(partner, held)).isNull();
    assertThat(BalanceCalculator.uncounted(partner, loose)).isEqualTo(UncountedReason.UNREADABLE);
  }

  @Test
  @DisplayName("Strength: a timed hold counts its sets, full sets, never as a lift")
  void timedHoldInStrength() {
    Movement hollow = movement("Hollow Position", Category.CORE, new PerSet(15, null, 60, null), ABS, null, null);
    Wod accessory = wod(WodType.FOR_LOAD, ScoreType.LOAD);
    line(accessory, PUSH_UP, "10").setSets(3);
    WodMovement plank = line(accessory, hollow, null);
    plank.setDurationSeconds(30);
    plank.setSets(3);

    WeekTotals totals = totals(accessory, null);

    assertThat(moving(totals, ABS)).isCloseTo(3, within(1e-9));
    assertThat(totals.lifts()).containsKey("Push-up").doesNotContainKey("Hollow Position");
    assertThat(BalanceCalculator.uncounted(accessory, plank)).isNull();
  }

  @Test
  @DisplayName("A line with only a women's value (a group of women) reads it without a division")
  void womenValueAlone() {
    Movement bike = movement("Biking", Category.CARDIO, new PerSet(null, 2000, 240, 80), QUADS, null, null);
    Wod team = wod(WodType.FOR_TIME, ScoreType.TIME);
    WodMovement women = line(team, bike, null);
    women.setCaloriesFemale(40);

    assertThat(moving(totals(team, timed(300)), QUADS)).isCloseTo(0.5, within(1e-9));
    assertThat(BalanceCalculator.uncounted(team, women)).isNull();
  }

  @Test
  @DisplayName("A max test reads its score (time held over one set), else one set per attempt")
  void maxTest() {
    Movement handstand = movement("Handstand", Category.CORE, new PerSet(10, null, 60, null), CHEST, null, null);
    Wod hold = wod(WodType.FOR_QUALITY, ScoreType.TIME);
    hold.setStructure(WodStructure.MAX);
    WodMovement line = line(hold, handstand, null);

    assertThat(moving(totals(hold, timed(120)), CHEST)).isCloseTo(2, within(1e-9));
    assertThat(moving(totals(hold, null), CHEST)).isCloseTo(1, within(1e-9));
    hold.getRules().setAttemptsPerLift(3);
    assertThat(moving(totals(hold, null), CHEST)).isCloseTo(3, within(1e-9));
    assertThat(BalanceCalculator.uncounted(hold, line)).isNull();
  }

  @Test
  @DisplayName("A hold written \"3 x 30 s\" in strength counts its 3 sets")
  void timedHoldWrittenSets() {
    Movement plank = movement("Plank", Category.CORE, new PerSet(15, null, 60, null), ABS, null, null);
    Wod accessory = wod(WodType.FOR_LOAD, ScoreType.LOAD);
    line(accessory, plank, "3 x 30 s");

    assertThat(moving(totals(accessory, null), ABS)).isCloseTo(3, within(1e-9));
  }

  @Test
  @DisplayName("A team max line each member does reads the team's score over the team size")
  void teamMaxShared() {
    Movement carry = movement("Carry", Category.CARRY, new PerSet(null, 50, 60, null), GLUTES, null, null);
    Wod yoke = wod(WodType.FOR_QUALITY, ScoreType.DISTANCE);
    yoke.setStructure(WodStructure.MAX);
    yoke.setTeamSize(6);
    line(yoke, carry, null).setTeamSplit(WodMovement.TeamSplit.EACH);

    Score team = Score.builder().date(DAY).totalDistanceMeters(300.0).build();
    assertThat(moving(totals(new Workout(yoke, team, DAY, null, null, 6)), GLUTES)).isCloseTo(1, within(1e-9));

    Wod push = wod(WodType.AMRAP, ScoreType.REPS);
    push.setTimeCapSeconds(300);
    push.setTeamSize(4);
    WodMovement max = line(push, PUSH_UP, null);
    max.getRules().setMaxReps(true);
    max.setTeamSplit(WodMovement.TeamSplit.EACH);
    Score reps = Score.builder().date(DAY).reps(120).build();
    assertThat(moving(totals(new Workout(push, reps, DAY, null, null, 4)), CHEST)).isCloseTo(2, within(1e-9));
  }
}
