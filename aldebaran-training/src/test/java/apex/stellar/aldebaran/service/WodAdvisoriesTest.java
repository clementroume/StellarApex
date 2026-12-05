package apex.stellar.aldebaran.service;

import static org.assertj.core.api.Assertions.assertThat;

import apex.stellar.aldebaran.dto.WodAdvisory;
import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.entities.WodScaledLine;
import apex.stellar.aldebaran.model.enums.Category;
import apex.stellar.aldebaran.model.enums.Equipment;
import apex.stellar.aldebaran.model.enums.PerformedBy;
import apex.stellar.aldebaran.model.enums.Technique;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link WodAdvisories} (lot E, audit § 8). */
class WodAdvisoriesTest {

  private static final Movement THRUSTER =
      Movement.builder()
          .id(1L)
          .name("Thruster")
          .category(Category.SQUAT)
          .equipment(new HashSet<>(Set.of(Equipment.BARBELL)))
          .build();
  private static final Movement PULL_UP =
      Movement.builder().id(2L).name("Pull-up").category(Category.PULLING).build();

  private static Wod wod(WodType type, WodStructure structure, WodMovement... lines) {
    Wod wod =
        Wod.builder().title("T").wodType(type).structure(structure).scoreType(ScoreType.TIME).build();
    wod.getMovements().addAll(List.of(lines));
    return wod;
  }

  private static WodMovement line(Movement movement, String reps) {
    return WodMovement.builder()
        .movement(movement)
        .repsScheme(reps)
        .equipment(new HashSet<>(movement == THRUSTER ? Set.of("BARBELL") : Set.of()))
        .build();
  }

  private static List<String> codes(Wod wod) {
    return WodAdvisories.of(wod).stream().map(WodAdvisory::code).toList();
  }

  @Test
  @DisplayName("A clean WOD has nothing to check")
  void cleanWod() {
    WodMovement thruster = line(THRUSTER, "21");
    thruster.setWeight(43.0);
    assertThat(WodAdvisories.of(wod(WodType.FOR_TIME, WodStructure.ROUNDS, thruster, line(PULL_UP, "21"))))
        .isEmpty();
  }

  @Test
  @DisplayName("Lines without quantity or without load, numbered from 1")
  void quantityAndLoad() {
    Wod wod = wod(WodType.FOR_TIME, WodStructure.ROUNDS, line(PULL_UP, null), line(THRUSTER, "10"));
    assertThat(WodAdvisories.of(wod))
        .containsExactly(
            new WodAdvisory(WodAdvisories.LINE_NO_QUANTITY, 1),
            new WodAdvisory(WodAdvisories.LINE_NO_LOAD, 2));
    // Strength: the athlete picks the load
    assertThat(codes(wod(WodType.FOR_LOAD, WodStructure.SETS, line(THRUSTER, "5")))).isEmpty();
  }

  @Test
  @DisplayName("A percentage of RM on a movement that takes no load has no record")
  void percentWithoutRecord() {
    WodMovement pullUp = line(PULL_UP, "5");
    pullUp.setPercentOfRm(80.0);
    assertThat(codes(wod(WodType.FOR_LOAD, WodStructure.SETS, pullUp)))
        .containsExactly(WodAdvisories.PERCENT_NO_RECORD);
    // A movement that may be weighted: the line decides (review)
    Movement weightable =
        Movement.builder()
            .id(3L)
            .name("Strict Pull-up")
            .category(Category.PULLING)
            .techniques(new HashSet<>(Set.of(Technique.WEIGHTED)))
            .build();
    WodMovement plain = line(weightable, "5");
    plain.setPercentOfRm(80.0);
    assertThat(codes(wod(WodType.FOR_LOAD, WodStructure.SETS, plain)))
        .containsExactly(WodAdvisories.PERCENT_NO_RECORD);
    WodMovement weighted = line(weightable, "5");
    weighted.setPercentOfRm(80.0);
    weighted.setTechniques(new HashSet<>(Set.of("WEIGHTED")));
    assertThat(codes(wod(WodType.FOR_LOAD, WodStructure.SETS, weighted))).isEmpty();
  }

  @Test
  @DisplayName("A Scaled line identical to the RX one")
  void scaledSameAsRx() {
    WodMovement pullUp = line(PULL_UP, "10");
    pullUp.setScaled(WodScaledLine.builder().movement(PULL_UP).repsScheme("10").build());
    assertThat(codes(wod(WodType.FOR_TIME, WodStructure.ROUNDS, pullUp)))
        .containsExactly(WodAdvisories.SCALED_SAME_AS_RX);
    pullUp.setScaled(WodScaledLine.builder().movement(PULL_UP).repsScheme("5").build());
    assertThat(codes(wod(WodType.FOR_TIME, WodStructure.ROUNDS, pullUp))).isEmpty();
  }

  @Test
  @DisplayName("Done by the men of a team without an imposed composition; unequal AMRAP rounds")
  void teamAndRounds() {
    WodMovement pullUp = line(PULL_UP, "10");
    pullUp.getRules().setPerformedBy(PerformedBy.MEN);
    Wod team = wod(WodType.FOR_TIME, WodStructure.ROUNDS, pullUp);
    team.setTeamSize(2);
    assertThat(codes(team)).containsExactly(WodAdvisories.PERFORMED_BY_NO_COMPOSITION);

    WodMovement climbing = line(PULL_UP, "5");
    climbing.getRules().setRepsIncrement(1);
    assertThat(WodAdvisories.of(wod(WodType.AMRAP, WodStructure.ROUNDS, climbing)))
        .containsExactly(new WodAdvisory(WodAdvisories.ROUNDS_IRREGULAR, null));
  }
}
