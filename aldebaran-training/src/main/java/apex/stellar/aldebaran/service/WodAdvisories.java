package apex.stellar.aldebaran.service;

import apex.stellar.aldebaran.dto.FormatProfile;
import apex.stellar.aldebaran.dto.WodAdvisory;
import apex.stellar.aldebaran.model.entities.LineRules;
import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.entities.WodScaledLine;
import apex.stellar.aldebaran.model.enums.LineReps;
import apex.stellar.aldebaran.model.enums.Technique;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Points to check in a WOD being written (lot E, audit § 8): never blocking, shown by the editor's
 * preview next to the whiteboard. A WOD that breaks a rule is refused (400) before this; these are
 * WODs that are valid but probably incomplete or mistaken.
 */
public final class WodAdvisories {

  /** A line of the rounds without reps, distance, calories or time. */
  public static final String LINE_NO_QUANTITY = "LINE_NO_QUANTITY";

  /** A metcon line holding a load implement without its load. */
  public static final String LINE_NO_LOAD = "LINE_NO_LOAD";

  /** A percentage of RM on a movement that cannot carry a load, so without a record. */
  public static final String PERCENT_NO_RECORD = "PERCENT_NO_RECORD";

  /** A line of the official Scaled version identical to its RX line. */
  public static final String SCALED_SAME_AS_RX = "SCALED_SAME_AS_RX";

  /** A line done by the men or the women of a team whose composition is not imposed. */
  public static final String PERFORMED_BY_NO_COMPOSITION = "PERFORMED_BY_NO_COMPOSITION";

  /** AMRAP rounds that are not equal: the score is entered in total reps, not rounds + reps. */
  public static final String ROUNDS_IRREGULAR = "ROUNDS_IRREGULAR";

  private static final Set<WodType> METCONS =
      EnumSet.of(WodType.FOR_TIME, WodType.AMRAP, WodType.EMOM);

  private WodAdvisories() {}

  /**
   * The points to check of a WOD built from a request (lines in order, movements resolved).
   *
   * @param wod The WOD, after the format checks.
   * @return The advisories, lines numbered from 1; empty when nothing is to check.
   */
  public static List<WodAdvisory> of(Wod wod) {
    List<WodAdvisory> advisories = new ArrayList<>();
    FormatProfile profile = FormatProfiles.of(wod.getWodType(), wod.getStructure());
    boolean metcon = METCONS.contains(wod.getWodType());
    boolean irregular = false;
    List<WodMovement> lines = wod.getMovements();
    for (int i = 0; i < lines.size(); i++) {
      WodMovement line = lines.get(i);
      int number = i + 1;
      LineRules rules = line.getRules();
      Movement movement = line.getMovement();
      if (metcon
          && profile != null
          && profile.lineReps() == LineReps.LINE
          && FormatProfiles.quantities(line).isEmpty()) {
        advisories.add(new WodAdvisory(LINE_NO_QUANTITY, number));
      }
      if (metcon && movement != null && holdsLoad(movement, line) && !loaded(line)) {
        advisories.add(new WodAdvisory(LINE_NO_LOAD, number));
      }
      if (line.getPercentOfRm() != null
          && movement != null
          && !(movement.isLoadable() && holdsLoad(movement, line))) {
        advisories.add(new WodAdvisory(PERCENT_NO_RECORD, number));
      }
      if (sameAsRx(line)) {
        advisories.add(new WodAdvisory(SCALED_SAME_AS_RX, number));
      }
      if (wod.getTeamSize() != null
          && rules.getPerformedBy() != null
          && wod.getRules().getTeamMen() == null) {
        advisories.add(new WodAdvisory(PERFORMED_BY_NO_COMPOSITION, number));
      }
      if (line.getSegment() == WodMovement.Segment.MAIN
          && (rules.isMaxReps() || rules.getRepsIncrement() != null)) {
        irregular = true;
      }
    }
    if (irregular
        && wod.getWodType() == WodType.AMRAP
        && wod.getStructure() == WodStructure.ROUNDS) {
      advisories.add(new WodAdvisory(ROUNDS_IRREGULAR, null));
    }
    return advisories;
  }

  /** The line holds a load implement (a bar, bells, a ball...) or a weighted variant. */
  private static boolean holdsLoad(Movement movement, WodMovement line) {
    return CatalogRules.loadOf(
                CatalogRules.Spec.of(movement), line.getEquipment(), line.getTechniques())
            != null
        || line.getTechniques().contains(Technique.WEIGHTED.name());
  }

  private static boolean loaded(WodMovement line) {
    return line.getWeight() != null
        || line.getWeightFemale() != null
        || line.getPercentOfRm() != null
        || line.getRules().getBodyweightRatio() != null
        || line.getRules().getBodyweightRatioFemale() != null;
  }

  /** The Scaled line changes nothing of the RX line. */
  private static boolean sameAsRx(WodMovement line) {
    WodScaledLine scaled = line.getScaled();
    if (scaled == null || scaled.getMovement() == null || line.getMovement() == null) {
      return false;
    }
    return Objects.equals(scaled.getMovement().getId(), line.getMovement().getId())
        && scaled.getEquipment().equals(line.getEquipment())
        && scaled.getTechniques().equals(line.getTechniques())
        && Objects.equals(blankToNull(scaled.getRepsScheme()), blankToNull(line.getRepsScheme()))
        && Objects.equals(scaled.getWeight(), line.getWeight())
        && Objects.equals(scaled.getWeightFemale(), line.getWeightFemale())
        && Objects.equals(scaled.getDistance(), line.getDistance())
        && Objects.equals(scaled.getCalories(), line.getCalories())
        && Objects.equals(scaled.getCaloriesFemale(), line.getCaloriesFemale())
        && Objects.equals(scaled.getHeight(), line.getHeight())
        && Objects.equals(scaled.getHeightFemale(), line.getHeightFemale())
        && Objects.equals(scaled.getDurationSeconds(), line.getDurationSeconds());
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
