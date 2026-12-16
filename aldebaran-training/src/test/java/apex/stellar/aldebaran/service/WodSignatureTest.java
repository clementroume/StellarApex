package apex.stellar.aldebaran.service;

import static org.assertj.core.api.Assertions.assertThat;

import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.entities.WodScaledLine;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.enums.Unit;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WodSignatureTest {

  private static final Movement THRUSTER = Movement.builder().id(1L).name("Thruster").build();
  private static final Movement PULL_UP = Movement.builder().id(2L).name("Pull-up").build();
  private static final Movement RING_ROW = Movement.builder().id(3L).name("Ring Row").build();

  /** Fran: 21-15-9 Thrusters (weight / weightFemale in unit) and Pull-ups. */
  private static Wod fran(double men, double women, Unit unit, String title, Integer cap) {
    WodMovement thruster =
        WodMovement.builder()
            .orderIndex(0)
            .movement(THRUSTER)
            .weight(men)
            .weightFemale(women)
            .weightUnit(unit)
            .build();
    WodMovement pullUp = WodMovement.builder().orderIndex(1).movement(PULL_UP).build();
    return Wod.builder()
        .title(title)
        .wodType(WodType.FOR_TIME)
        .structure(WodStructure.SCHEME)
        .scoreType(ScoreType.TIME)
        .repScheme("21-15-9")
        .timeCapSeconds(cap)
        .movements(new ArrayList<>(List.of(thruster, pullUp)))
        .build();
  }

  private static boolean same(Wod a, Wod b) {
    return WodSignature.of(a).matches(WodSignature.of(b));
  }

  @Test
  @DisplayName("Fran in lb is Fran in kg, whatever its title, notes or time cap")
  void unitsTitlesAndCaps() {
    Wod catalog = fran(95, 65, Unit.LBS, "Fran", null);
    assertThat(same(fran(43, 29, Unit.KG, "Thrusters + tractions", 600), catalog)).isTrue();
    assertThat(same(fran(95, 65, Unit.LBS, "My Fran", null), catalog)).isTrue();
  }

  @Test
  @DisplayName("Loads within 10 % still read as the benchmark (40 or 45 kg for 43), not beyond")
  void margin() {
    Wod catalog = fran(95, 65, Unit.LBS, "Fran", null);
    assertThat(same(fran(40, 30, Unit.KG, "a", null), catalog)).isTrue();
    assertThat(same(fran(45, 30, Unit.KG, "b", null), catalog)).isTrue();
    assertThat(same(fran(50, 35, Unit.KG, "c", null), catalog)).isFalse();
    assertThat(WodSignature.close(null, 43.0)).isFalse();
    assertThat(WodSignature.close(null, null)).isTrue();
  }

  @Test
  @DisplayName("Another scheme, movement, variant or line order is another WOD; the Scaled version never counts")
  void structure() {
    Wod catalog = fran(95, 65, Unit.LBS, "Fran", null);
    Wod scheme = fran(95, 65, Unit.LBS, "Fran", null);
    scheme.setRepScheme("15-12-9");
    assertThat(same(scheme, catalog)).isFalse();

    Wod swapped = fran(95, 65, Unit.LBS, "Fran", null);
    swapped.getMovements().get(0).setOrderIndex(2);
    assertThat(same(swapped, catalog)).isFalse();

    Wod chest = fran(95, 65, Unit.LBS, "Fran", null);
    chest.getMovements().get(1).getTechniques().add("CHEST_TO_BAR");
    assertThat(same(chest, catalog)).isFalse();

    Wod scaled = fran(95, 65, Unit.LBS, "Fran", null);
    WodMovement pullUp = scaled.getMovements().get(1);
    pullUp.setScaled(WodScaledLine.builder().wodMovement(pullUp).movement(RING_ROW).build());
    assertThat(same(scaled, catalog)).isTrue();
  }
}
