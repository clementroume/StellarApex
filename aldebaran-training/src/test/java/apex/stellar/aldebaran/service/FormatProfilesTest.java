package apex.stellar.aldebaran.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import apex.stellar.aldebaran.dto.FormatProfile;
import apex.stellar.aldebaran.exception.InvalidWodException;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.enums.LineQuantity;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.entities.WodBlock;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.enums.FormatField;
import apex.stellar.aldebaran.model.enums.LineReps;
import apex.stellar.aldebaran.model.enums.ScoreMode;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Unit tests for {@link FormatProfiles} (lot E, phase 5 bis). */
class FormatProfilesTest {

  private static Wod wod(WodType type, WodStructure structure, ScoreType score, WodMovement... lines) {
    Wod wod = Wod.builder().title("T").wodType(type).structure(structure).scoreType(score).build();
    wod.getMovements().addAll(List.of(lines));
    return wod;
  }

  private static WodMovement line(String reps) {
    return WodMovement.builder().orderIndex(1).repsScheme(reps).build();
  }

  @Test
  @DisplayName("Every sub-category of every format has a profile, its default score first")
  void everyFormatHasAProfile() {
    for (WodType type : WodType.values()) {
      for (WodStructure structure : WodStructure.values()) {
        if (structure.allowedIn(type)) {
          FormatProfile profile = FormatProfiles.of(type, structure);
          assertThat(profile).as(type + ":" + structure).isNotNull();
          assertThat(profile.allowedFields()).containsAll(profile.requiredFields());
        }
      }
    }
    assertThat(FormatProfiles.all()).hasSize(20);
    assertThat(FormatProfiles.of(WodType.FOR_LOAD, WodStructure.MAX).loads()).isEmpty();
    assertThat(FormatProfiles.of(WodType.FOR_QUALITY, WodStructure.MAX).lineReps())
        .isEqualTo(LineReps.NONE);
  }

  @Test
  @DisplayName("The WODs of the demo programs all fit their profile")
  void demoProgramsFit() throws Exception {
    JsonNode root;
    try (InputStream in = getClass().getResourceAsStream("/demo/programs.json")) {
      root = JsonMapper.builder().build().readTree(in);
    }
    List<JsonNode> wods = new ArrayList<>();
    collect(root, wods);
    assertThat(wods).hasSizeGreaterThan(300);
    List<String> refused = new ArrayList<>();
    for (JsonNode node : wods) {
      try {
        FormatProfiles.check(fromJson(node));
      } catch (InvalidWodException e) {
        refused.add(node.path("title").asString() + " (" + node.path("wodType").asString() + ":"
            + node.path("structure").asString() + "): " + e.getMessage() + " " + List.of(e.getArgs()));
      }
    }
    assertThat(refused).isEmpty();
  }

  @Test
  @DisplayName("For Load Max: N from repMax, one line, no load, no sets, score WEIGHT")
  void nRmTest() {
    Wod ok = wod(WodType.FOR_LOAD, WodStructure.MAX, ScoreType.WEIGHT, line("5"));
    ok.setRepMax(5);
    assertThatCode(() -> FormatProfiles.check(ok)).doesNotThrowAnyException();
    // Rest as needed between attempts (D250)
    ok.getRules().setRestAsNeeded(true);
    assertThatCode(() -> FormatProfiles.check(ok)).doesNotThrowAnyException();

    Wod loaded = wod(WodType.FOR_LOAD, WodStructure.MAX, ScoreType.WEIGHT, line("5"));
    loaded.setRepMax(5);
    loaded.getMovements().getFirst().setWeight(60.0);
    assertThatThrownBy(() -> FormatProfiles.check(loaded))
        .isInstanceOf(InvalidWodException.class)
        .hasMessage("error.wod.format.line.load");

    Wod noN = wod(WodType.FOR_LOAD, WodStructure.MAX, ScoreType.WEIGHT, line(null));
    assertThatThrownBy(() -> FormatProfiles.check(noN)).hasMessage("error.wod.format.field.required");

    Wod otherReps = wod(WodType.FOR_LOAD, WodStructure.MAX, ScoreType.WEIGHT, line("3"));
    otherReps.setRepMax(5);
    assertThatThrownBy(() -> FormatProfiles.check(otherReps)).hasMessage("error.wod.format.line.reps");

    Wod total = wod(WodType.FOR_LOAD, WodStructure.MAX, ScoreType.LOAD, line("1"), line("1"), line("1"));
    assertThatCode(() -> FormatProfiles.check(total)).doesNotThrowAnyException();
    total.setScoreType(ScoreType.WEIGHT);
    assertThatThrownBy(() -> FormatProfiles.check(total)).hasMessage("error.wod.format.score");

    Wod timed = wod(WodType.FOR_LOAD, WodStructure.MAX, ScoreType.TIME, line("1"));
    timed.setRepMax(1);
    assertThatThrownBy(() -> FormatProfiles.check(timed)).hasMessage("error.wod.format.score");
  }

  @Test
  @DisplayName("The Scaled format changes only what the format has (5.4)")
  void scaledFormatFollowsTheProfile() {
    Wod sets = wod(WodType.FOR_LOAD, WodStructure.SETS, ScoreType.WEIGHT, line("5"));
    sets.getRules().setScaledTimeCapSeconds(900);
    assertThatThrownBy(() -> FormatProfiles.check(sets)).hasMessage("error.wod.format.field.forbidden");
    Wod amrap = wod(WodType.AMRAP, WodStructure.ROUNDS, ScoreType.REPS, line("10"));
    amrap.setTimeCapSeconds(1200);
    amrap.getRules().setScaledTimeCapSeconds(900);
    assertThatCode(() -> FormatProfiles.check(amrap)).doesNotThrowAnyException();
    amrap.getRules().setScaledRepScheme("15-12-9");
    assertThatThrownBy(() -> FormatProfiles.check(amrap)).hasMessage("error.wod.format.field.forbidden");
  }

  @Test
  @DisplayName("A rotation belongs to an EMOM of intervals, never to a Death by or another format (10.4)")
  void rotationOnEmomOnly() {
    Wod emom = wod(WodType.EMOM, WodStructure.EVERY_MINUTE, ScoreType.NONE, line("10"), line("12"));
    emom.setEmomRounds(15);
    emom.getRules().setRotating(true);
    assertThatCode(() -> FormatProfiles.check(emom)).doesNotThrowAnyException();
    Wod amrap = wod(WodType.AMRAP, WodStructure.ROUNDS, ScoreType.REPS, line("10"), line("12"));
    amrap.setTimeCapSeconds(600);
    amrap.getRules().setRotating(true);
    assertThatThrownBy(() -> FormatProfiles.check(amrap)).hasMessage("error.wod.format.field.forbidden");
  }

  @Test
  @DisplayName("A calories score needs a line that counts calories (4.3)")
  void scoreQuantityNeedsALine() {
    apex.stellar.aldebaran.model.entities.Movement burpee =
        apex.stellar.aldebaran.model.entities.Movement.builder().name("Burpee").build();
    WodMovement line = line(null);
    line.setMovement(burpee);
    line.setRepsScheme("max");
    Wod intervals = wod(WodType.EMOM, WodStructure.INTERVALS, ScoreType.CALORIES, line);
    assertThatThrownBy(() -> FormatProfiles.check(intervals)).hasMessage("error.wod.format.score");
    burpee.setQuantities(new java.util.ArrayList<>(List.of(LineQuantity.CALORIES, LineQuantity.TIME)));
    assertThatCode(() -> FormatProfiles.check(intervals)).doesNotThrowAnyException();
  }

  @Test
  @DisplayName("Sets of several movements are scored as a total or not at all, never by the best set (4.2)")
  void setsOfSeveralMovements() {
    Wod one = wod(WodType.FOR_LOAD, WodStructure.SETS, ScoreType.WEIGHT, line("5"));
    assertThatCode(() -> FormatProfiles.check(one)).doesNotThrowAnyException();
    Wod two = wod(WodType.FOR_LOAD, WodStructure.SETS, ScoreType.WEIGHT, line("5"), line("10"));
    assertThatThrownBy(() -> FormatProfiles.check(two)).hasMessage("error.wod.format.score");
    two.setScoreType(ScoreType.LOAD);
    assertThatCode(() -> FormatProfiles.check(two)).doesNotThrowAnyException();
    two.setScoreType(ScoreType.NONE);
    assertThatCode(() -> FormatProfiles.check(two)).doesNotThrowAnyException();
  }

  @Test
  @DisplayName("Fields of another sub-category, team, vest and buy-in are refused where they make no sense")
  void forbiddenCombinations() {
    Wod amrapRounds = wod(WodType.AMRAP, WodStructure.ROUNDS, ScoreType.REPS, line("5"));
    amrapRounds.setTimeCapSeconds(1200);
    amrapRounds.setRounds(3);
    assertThatThrownBy(() -> FormatProfiles.check(amrapRounds))
        .hasMessage("error.wod.format.field.forbidden");

    Wod noDuration = wod(WodType.AMRAP, WodStructure.ROUNDS, ScoreType.REPS, line("5"));
    assertThatThrownBy(() -> FormatProfiles.check(noDuration))
        .hasMessage("error.wod.format.field.required");

    Wod vest = wod(WodType.FOR_LOAD, WodStructure.SETS, ScoreType.WEIGHT, line("5"));
    vest.setCarriedLoad(9.0);
    assertThatThrownBy(() -> FormatProfiles.check(vest)).hasMessage("error.wod.format.carried");

    Wod team = wod(WodType.FOR_QUALITY, WodStructure.PRACTICE, ScoreType.NONE, line("5"));
    team.setTeamSize(2);
    assertThatThrownBy(() -> FormatProfiles.check(team)).hasMessage("error.wod.format.team");

    WodMovement buyIn = line("10");
    buyIn.setSegment(WodMovement.Segment.BUY_IN);
    Wod single = wod(WodType.FOR_TIME, WodStructure.SINGLE, ScoreType.TIME, buyIn, line("50"));
    assertThatThrownBy(() -> FormatProfiles.check(single)).hasMessage("error.wod.format.segments");
    Wod chipper = wod(WodType.FOR_TIME, WodStructure.CHIPPER, ScoreType.TIME, buyIn, line("50"));
    assertThatCode(() -> FormatProfiles.check(chipper)).doesNotThrowAnyException();

    // T.J.: a max set until a total, in a single For Time
    Wod tj = wod(WodType.FOR_TIME, WodStructure.SINGLE, ScoreType.TIME, line("10"), line("max"));
    assertThatCode(() -> FormatProfiles.check(tj)).doesNotThrowAnyException();

    Wod emomBlocks = wod(WodType.EMOM, WodStructure.EVERY_MINUTE, ScoreType.NONE, line("5"));
    emomBlocks.setEmomRounds(10);
    emomBlocks.getBlocks().add(WodBlock.builder().blockIndex(1).build());
    assertThatThrownBy(() -> FormatProfiles.check(emomBlocks)).hasMessage("error.wod.format.blocks");

    Wod sumOfRounds = wod(WodType.AMRAP, WodStructure.ROUNDS, ScoreType.REPS, line("5"));
    sumOfRounds.setTimeCapSeconds(600);
    sumOfRounds.getRules().setScoreMode(ScoreMode.SUM_OF_ROUND_TIMES);
    assertThatThrownBy(() -> FormatProfiles.check(sumOfRounds)).hasMessage("error.wod.format.score");
  }

  @Test
  @DisplayName("Lines: max only where a round can end, one load at most, cut-off in For Time only")
  void lineRules() {
    WodMovement max = line(null);
    max.getRules().setMaxReps(true);
    Wod forTime = wod(WodType.FOR_TIME, WodStructure.ROUNDS, ScoreType.TIME, max);
    forTime.setRounds(3);
    assertThatThrownBy(() -> FormatProfiles.check(forTime))
        .hasMessage("error.wod.format.line.quantity");

    WodMovement maxHspu = line(null);
    maxHspu.getRules().setMaxReps(true);
    Wod moore = wod(WodType.AMRAP, WodStructure.ROUNDS, ScoreType.ROUNDS, maxHspu);
    moore.setTimeCapSeconds(1200);
    assertThatCode(() -> FormatProfiles.check(moore)).doesNotThrowAnyException();

    WodMovement twoLoads = line("5");
    twoLoads.setWeight(60.0);
    twoLoads.setPercentOfRm(70.0);
    Wod sets = wod(WodType.FOR_LOAD, WodStructure.SETS, ScoreType.WEIGHT, twoLoads);
    assertThatThrownBy(() -> FormatProfiles.check(sets)).hasMessage("error.wod.format.line.loads");

    WodMovement cutoff = line("10");
    cutoff.getRules().setCutoffSeconds(300);
    Wod amrap = wod(WodType.AMRAP, WodStructure.ROUNDS, ScoreType.REPS, cutoff);
    amrap.setTimeCapSeconds(600);
    assertThatThrownBy(() -> FormatProfiles.check(amrap)).hasMessage("error.wod.format.cutoff");

    // A Death by takes its reps from the ladder, two movements at most
    Wod deathBy = wod(WodType.EMOM, WodStructure.DEATH_BY, ScoreType.ROUNDS, line(null), line(null), line(null));
    deathBy.setLadderStart(1);
    deathBy.setLadderStep(1);
    assertThatThrownBy(() -> FormatProfiles.check(deathBy)).hasMessage("error.wod.format.lines.max");
  }

  @Test
  @DisplayName("D252: a Death by scored in reps, team For Load schemes and team For Quality maxes")
  void openedProfiles() {
    Wod deathBy = wod(WodType.EMOM, WodStructure.DEATH_BY, ScoreType.REPS, line(null), line(null));
    deathBy.setLadderStart(10);
    deathBy.setLadderStep(2);
    // Two rounds in each window (Open 14.2, D253)
    deathBy.setRounds(2);
    assertThatCode(() -> FormatProfiles.check(deathBy)).doesNotThrowAnyException();

    Wod scheme = wod(WodType.FOR_LOAD, WodStructure.SCHEME, ScoreType.LOAD, line(null));
    scheme.setRepScheme("5-4-3-2-1");
    scheme.setTeamSize(3);
    // A time limit to climb the scheme (D253)
    scheme.setTimeCapSeconds(600);
    assertThatCode(() -> FormatProfiles.check(scheme)).doesNotThrowAnyException();

    Wod yoke = wod(WodType.FOR_QUALITY, WodStructure.MAX, ScoreType.DISTANCE, line(null));
    yoke.setTimeCapSeconds(180);
    yoke.setTeamSize(6);
    assertThatCode(() -> FormatProfiles.check(yoke)).doesNotThrowAnyException();
  }

  @Test
  @DisplayName("Ladders: For Time by values or ascending; a last rung needs an ascending ladder")
  void ladders() {
    Wod open = wod(WodType.FOR_TIME, WodStructure.LADDER, ScoreType.TIME, line(null));
    assertThatThrownBy(() -> FormatProfiles.check(open)).hasMessage("error.wod.format.field.required");
    open.setRepScheme("21-15-9-9-15-21");
    assertThatCode(() -> FormatProfiles.check(open)).doesNotThrowAnyException();

    Wod feeks = wod(WodType.FOR_TIME, WodStructure.LADDER, ScoreType.TIME, line(null));
    feeks.setLadderStart(2);
    feeks.setLadderStep(2);
    feeks.getRules().setLadderEnd(16);
    assertThatCode(() -> FormatProfiles.check(feeks)).doesNotThrowAnyException();
    assertThat(FormatProfiles.filledFields(feeks)).contains(FormatField.LADDER_END);

    Wod endOnly = wod(WodType.FOR_TIME, WodStructure.LADDER, ScoreType.TIME, line(null));
    endOnly.setRepScheme("1-2-3");
    endOnly.getRules().setLadderEnd(16);
    assertThatThrownBy(() -> FormatProfiles.check(endOnly)).hasMessage("error.wod.format.field.required");
  }

  @Test
  @DisplayName("A WOD without sub-category (older WODs) is not checked")
  void noStructureNoCheck() {
    Wod legacy = wod(WodType.AMRAP, null, ScoreType.TIME, line("5"));
    assertThatCode(() -> FormatProfiles.check(legacy)).doesNotThrowAnyException();
  }

  private static void collect(JsonNode node, List<JsonNode> wods) {
    if (node.isObject()) {
      if (node.has("wodType")) {
        wods.add(node);
      }
      node.values().forEach(child -> collect(child, wods));
    } else if (node.isArray()) {
      node.values().forEach(child -> collect(child, wods));
    }
  }

  private static Integer integer(JsonNode node, String field) {
    return node.hasNonNull(field) ? node.get(field).asInt() : null;
  }

  private static Double decimal(JsonNode node, String field) {
    return node.hasNonNull(field) ? node.get(field).asDouble() : null;
  }

  private static String text(JsonNode node, String field) {
    return node.hasNonNull(field) ? node.get(field).asString() : null;
  }

  private static Wod fromJson(JsonNode node) {
    Wod wod =
        Wod.builder()
            .title(text(node, "title"))
            .wodType(WodType.valueOf(text(node, "wodType")))
            .structure(node.hasNonNull("structure") ? WodStructure.valueOf(text(node, "structure")) : null)
            .scoreType(ScoreType.valueOf(text(node, "scoreType")))
            .rounds(integer(node, "rounds"))
            .restSeconds(integer(node, "restSeconds"))
            .timeCapSeconds(integer(node, "timeCapSeconds"))
            .emomInterval(integer(node, "emomInterval"))
            .emomRounds(integer(node, "emomRounds"))
            .repsPerRound(integer(node, "repsPerRound"))
            .repMax(integer(node, "repMax"))
            .repScheme(text(node, "repScheme"))
            .teamSize(integer(node, "teamSize"))
            .carriedLoad(decimal(node, "carriedLoad"))
            .build();
    for (JsonNode m : node.path("movements").values()) {
      WodMovement line =
          WodMovement.builder()
              .orderIndex(integer(m, "orderIndex"))
              .repsScheme(text(m, "repsScheme"))
              .sets(integer(m, "sets"))
              .distance(decimal(m, "distance"))
              .calories(integer(m, "calories"))
              .caloriesFemale(integer(m, "caloriesFemale"))
              .durationSeconds(integer(m, "durationSeconds"))
              .weight(decimal(m, "weight"))
              .weightFemale(decimal(m, "weightFemale"))
              .percentOfRm(decimal(m, "percentOfRm"))
              .complexGroup(integer(m, "complexGroup"))
              .segment(
                  m.hasNonNull("segment")
                      ? WodMovement.Segment.valueOf(text(m, "segment"))
                      : WodMovement.Segment.MAIN)
              .build();
      wod.getMovements().add(line);
    }
    return wod;
  }
}
