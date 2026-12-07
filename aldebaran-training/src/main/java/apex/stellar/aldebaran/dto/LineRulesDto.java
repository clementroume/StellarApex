package apex.stellar.aldebaran.dto;

import apex.stellar.aldebaran.model.enums.PerformedBy;
import apex.stellar.aldebaran.model.enums.Unit;
import apex.stellar.aldebaran.model.enums.UnitField;
import apex.stellar.aldebaran.validation.UnitOf;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * Rules of a WOD line added by lot E (D198), in requests and responses. A missing object means none
 * of them.
 */
public record LineRulesDto(
    // --- Block and relay group of the line, or null ---
    @Min(value = 1, message = "{validation.order.positive}") Integer blockIndex,
    @Min(value = 1, message = "{validation.order.positive}") Integer groupIndex,
    // --- Variable quantities ---
    @DecimalMin(value = "0.0", inclusive = false, message = "{validation.value.positive}")
        Double repDistance,
    @UnitOf(UnitField.LENGTH) Unit repDistanceUnit,
    @Size(max = 50, message = "{validation.wod.repsScheme.size}") String repsSchemeFemale,
    @Size(max = 100, message = "{validation.wod.repScheme.size}") String distanceScheme,
    @DecimalMin(value = "0.0", inclusive = false, message = "{validation.value.positive}")
        Double distanceFemale,
    @Min(value = 1, message = "{validation.value.positive}") Integer repsIncrement,
    @Min(value = 1, message = "{validation.value.positive}") Integer repsIncrementEveryRounds,
    // --- Load and effort ---
    @DecimalMin(value = "0.0", inclusive = false, message = "{validation.value.positive}")
        Double bodyweightRatio,
    @DecimalMin(value = "0.0", inclusive = false, message = "{validation.value.positive}")
        Double bodyweightRatioFemale,
    Boolean unbroken,
    Boolean maxReps,
    @Min(value = 1, message = "{validation.value.positive}") Integer cutoffSeconds,
    @Min(value = 1, message = "{validation.value.positive}") Integer cutoffSecondsFemale,
    @Min(value = 1, message = "{validation.order.positive}") Integer partnerHoldLine,
    // --- Official Scaled version ---
    Boolean scaledRemoved,
    Boolean scaledOnly,
    @Size(max = 4000, message = "{validation.wod.notes.size}") String scaledStandardEn,
    @Size(max = 4000, message = "{validation.wod.notes.size}") String scaledStandardFr,
    // --- Rare rules (FR / EN) ---
    @Size(max = 4000, message = "{validation.wod.notes.size}") String standardEn,
    @Size(max = 4000, message = "{validation.wod.notes.size}") String standardFr,
    // --- Team ---
    @Min(value = 1, message = "{validation.value.positive}") Integer workersAtOnce,
    @Min(value = 2, message = "{validation.wod.athletesOnImplement.min}") Integer athletesOnImplement,
    PerformedBy performedBy,
    Boolean carriesLoad) {

  /** No rule set. */
  public static final LineRulesDto NONE =
      new LineRulesDto(
          null, null, null, null, null, null, null, null, null, null, null, false, false, null,
          null, null, false, false, null, null, null, null, null, null, null, false);

  /** Absent flags are false. */
  public LineRulesDto {
    if (unbroken == null) {
      unbroken = false;
    }
    if (maxReps == null) {
      maxReps = false;
    }
    if (scaledRemoved == null) {
      scaledRemoved = false;
    }
    if (scaledOnly == null) {
      scaledOnly = false;
    }
    if (carriesLoad == null) {
      carriesLoad = false;
    }
  }
}
