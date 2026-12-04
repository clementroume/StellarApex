package apex.stellar.aldebaran.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import apex.stellar.aldebaran.exception.InvalidScoreException;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.WodBlock;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.entities.WodMovementPositionValue;
import apex.stellar.aldebaran.model.enums.PositionField;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ScoreModelRulesTest {

  private static WodMovement line(int order, int block, String reps, String repsFemale) {
    WodMovement line = new WodMovement();
    line.setOrderIndex(order);
    line.setRepsScheme(reps);
    line.getRules().setBlockIndex(block);
    line.getRules().setRepsSchemeFemale(repsFemale);
    return line;
  }

  /** 16.2-like: block 1 = 25 + 50 (women 25 + 40), block 2 = 15 (13 the 2nd time). */
  private static Wod tiers(boolean repeat) {
    WodMovement third = line(3, 2, "15", null);
    third
        .getPositionValues()
        .add(
            WodMovementPositionValue.builder()
                .position(2)
                .field(PositionField.REPS)
                .value(13.0)
                .build());
    Wod wod =
        Wod.builder()
            .movements(
                new ArrayList<>(
                    List.of(line(1, 1, "25", null), line(2, 1, "50", "40"), third)))
            .blocks(
                new ArrayList<>(
                    List.of(
                        WodBlock.builder().blockIndex(1).build(),
                        WodBlock.builder().blockIndex(2).build())))
            .build();
    wod.getRules().setBlocksRepeat(repeat);
    return wod;
  }

  @Test
  @DisplayName("Total of the blocks done before the block reached, plus the reps in it")
  void tiersTotal() {
    assertThat(ScoreModelRules.tiersTotal(tiers(false), 1, 10, false)).isEqualTo(10);
    assertThat(ScoreModelRules.tiersTotal(tiers(false), 2, 4, false)).isEqualTo(79);
    assertThat(ScoreModelRules.tiersTotal(tiers(false), 2, 4, true)).isEqualTo(69);
    // Repeated: 75 + 15 + 75 + 13 + 2
    assertThat(ScoreModelRules.tiersTotal(tiers(true), 5, 2, false)).isEqualTo(180);
  }

  @Test
  @DisplayName("Past the last block without repeat, or non-numeric reps, are refused")
  void tiersRefused() {
    assertThatThrownBy(() -> ScoreModelRules.tiersTotal(tiers(false), 3, 0, false))
        .isInstanceOf(InvalidScoreException.class);
    Wod text = tiers(false);
    text.getMovements().getFirst().setRepsScheme("max");
    assertThatThrownBy(() -> ScoreModelRules.tiersTotal(text, 2, 0, false))
        .isInstanceOf(InvalidScoreException.class);
  }

  @Test
  @DisplayName("Sum of times")
  void sum() {
    assertThat(ScoreModelRules.sum(List.of(60, 70, 80))).isEqualTo(210);
  }

  @Test
  @DisplayName("Independent windows: an AMRAP's blocks that do not repeat, one per block round (The Chief)")
  void windows() {
    Wod chief =
        Wod.builder()
            .wodType(Wod.WodType.AMRAP)
            .blocks(new ArrayList<>(List.of(WodBlock.builder().blockIndex(1).rounds(5).build())))
            .build();
    assertThat(ScoreModelRules.windows(chief)).isEqualTo(5);

    chief.getBlocks().add(WodBlock.builder().blockIndex(2).build());
    assertThat(ScoreModelRules.windows(chief)).isEqualTo(6);

    // Repeated blocks are tiers (17.2), and so are the blocks of a For Time (16.2)
    chief.getRules().setBlocksRepeat(true);
    assertThat(ScoreModelRules.windows(chief)).isZero();
    chief.getRules().setBlocksRepeat(false);
    chief.setWodType(Wod.WodType.FOR_TIME);
    assertThat(ScoreModelRules.windows(chief)).isZero();
  }

  @Test
  @DisplayName("Capped only with a time cap, a block's cap or a line's cut-off (lot E 9.2)")
  void canBeCapped() {
    WodMovement run = line(1, 1, "50", null);
    Wod wod = Wod.builder().movements(new ArrayList<>(List.of(run))).build();
    assertThat(ScoreModelRules.canBeCapped(wod)).isFalse();

    run.getRules().setCutoffSeconds(180);
    assertThat(ScoreModelRules.canBeCapped(wod)).isTrue();

    run.getRules().setCutoffSeconds(null);
    wod.getBlocks().add(WodBlock.builder().blockIndex(1).timeCapSeconds(480).build());
    assertThat(ScoreModelRules.canBeCapped(wod)).isTrue();

    wod.getBlocks().clear();
    wod.setTimeCapSeconds(1200);
    assertThat(ScoreModelRules.canBeCapped(wod)).isTrue();
  }
}
