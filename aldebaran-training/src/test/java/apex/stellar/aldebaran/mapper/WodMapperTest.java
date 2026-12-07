package apex.stellar.aldebaran.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import apex.stellar.aldebaran.dto.WodRequest;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link WodMapper#updateEntity}. */
class WodMapperTest {

  private final WodMapper mapper = new WodMapperImpl();

  @Test
  @DisplayName("An update clears the time cap, the EMOM fields and the rep scheme the request leaves out")
  void updateClearsOptionalFields() {
    Wod wod =
        Wod.builder()
            .title("T")
            .wodType(WodType.EMOM)
            .structure(WodStructure.INTERVALS)
            .scoreType(ScoreType.REPS)
            .timeCapSeconds(600)
            .emomInterval(60)
            .emomRounds(5)
            .repScheme("21-15-9")
            .build();
    WodRequest request =
        new WodRequest(
            "T", WodType.AMRAP, null, ScoreType.REPS, null, null, true, false, null, null, null,
            null, null, null, null, null, null, null, null, List.of(), null, null, null, null,
            null, null, null, null, WodStructure.ROUNDS, null, null, null);

    mapper.updateEntity(request, wod);

    assertThat(wod.getTimeCapSeconds()).isNull();
    assertThat(wod.getEmomInterval()).isNull();
    assertThat(wod.getEmomRounds()).isNull();
    assertThat(wod.getRepScheme()).isNull();
    assertThat(wod.getWodType()).isEqualTo(WodType.AMRAP);
  }
}
