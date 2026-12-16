package apex.stellar.aldebaran.service;

import apex.stellar.aldebaran.model.entities.LineRules;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.WodBlock;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.enums.Unit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Recognizes a benchmark (A12, D320): two WODs are the same workout when they share the same
 * skeleton (format, sub-category, rounds, schemes, team, and every line in order: movement, variant
 * done, reps, calories, durations, sets) and their measured values (loads, heights, distances,
 * carried load), in kg (exact conversion), cm (box heights through their equivalence) and m, are
 * within {@link #MARGIN} of each other (95 lb = 43 kg; 40 or 45 kg still read as 43). Titles,
 * texts, notes, family, time caps, the Scaled version, standards and tie-breaks never count. Pure
 * functions.
 */
public final class WodSignature {

  /** Relative margin on a measured value (of the larger of the two). */
  static final double MARGIN = 0.10;

  private WodSignature() {}

  /**
   * A WOD's signature.
   *
   * @param skeleton What must be equal.
   * @param measures What must be close, in the same order on both sides (null = none).
   */
  public record Signature(String skeleton, List<@Nullable Double> measures) {

    /**
     * Whether another signature describes the same workout.
     *
     * @param other The other signature.
     * @return True when the skeletons are equal and every measure is within the margin.
     */
    public boolean matches(Signature other) {
      if (!skeleton.equals(other.skeleton) || measures.size() != other.measures.size()) {
        return false;
      }
      for (int i = 0; i < measures.size(); i++) {
        if (!close(measures.get(i), other.measures.get(i))) {
          return false;
        }
      }
      return true;
    }
  }

  /**
   * The signature of a WOD.
   *
   * @param wod The WOD, with its lines and their movements.
   * @return Its signature.
   */
  public static Signature of(Wod wod) {
    StringBuilder s = new StringBuilder();
    List<@Nullable Double> measures = new ArrayList<>();
    s.append(wod.getWodType())
        .append('|')
        .append(wod.getStructure())
        .append('|')
        .append(wod.getScoreType());
    field(s, wod.getRounds());
    field(s, wod.getRepScheme() == null ? null : wod.getRepScheme().replaceAll("\\s", ""));
    field(s, wod.getWorkSeconds());
    field(s, wod.getRestSeconds());
    field(s, wod.getEmomInterval());
    field(s, wod.getEmomRounds());
    field(s, wod.getLadderStart());
    field(s, wod.getLadderStep());
    field(s, wod.getRepMax());
    field(s, wod.getTeamSize());
    field(s, wod.getTeamMode());
    Unit carriedUnit = wod.getCarriedLoadUnit() != null ? wod.getCarriedLoadUnit() : Unit.KG;
    measures.add(base(wod.getCarriedLoad(), carriedUnit));
    measures.add(base(wod.getCarriedLoadFemale(), carriedUnit));
    s.append("|B")
        .append(
            wod.getBlocks().stream()
                .sorted(Comparator.comparing(WodBlock::getBlockIndex))
                .map(b -> b.getBlockIndex() + ":" + b.getRounds() + ":" + b.getRestAfterSeconds())
                .collect(Collectors.joining(",")));
    wod.getMovements().stream()
        .sorted(Comparator.comparing(WodMovement::getOrderIndex))
        .filter(l -> l.getRules() == null || !l.getRules().isScaledOnly())
        .forEach(l -> line(s, measures, l));
    return new Signature(s.toString(), Collections.unmodifiableList(measures));
  }

  private static void line(StringBuilder s, List<@Nullable Double> measures, WodMovement l) {
    LineRules r = l.getRules() != null ? l.getRules() : new LineRules();
    s.append("|L").append(l.getMovement().getId()).append(':').append(LiftVariant.key(l));
    field(s, l.getSegment());
    field(s, r.getBlockIndex());
    field(s, r.getGroupIndex());
    field(s, l.getComplexGroup());
    field(s, l.getTeamSplit());
    field(s, l.getRepsScheme() == null ? null : l.getRepsScheme().replaceAll("\\s", ""));
    field(s, r.getRepsSchemeFemale() == null ? null : r.getRepsSchemeFemale().replaceAll("\\s", ""));
    field(s, l.getSets());
    field(s, l.getCalories());
    field(s, l.getCaloriesFemale());
    field(s, l.getDurationSeconds());
    field(s, l.getPercentOfRm());
    field(s, l.getRmReps());
    field(s, r.getDistanceScheme());
    field(s, r.isMaxReps());
    field(s, r.isUnbroken());
    field(s, r.getRepsIncrement());
    Unit weightUnit = l.getWeightUnit() != null ? l.getWeightUnit() : Unit.KG;
    // The exact conversion, in the middle of what boxes load (95 lb: 43 kg, boxes 40 or 45)
    measures.add(base(l.getWeight(), weightUnit));
    measures.add(base(l.getWeightFemale(), weightUnit));
    Unit heightUnit = l.getHeightUnit() != null ? l.getHeightUnit() : Unit.CENTIMETERS;
    boolean box = l.getEquipment().contains("BOX");
    measures.add(UnitEquivalence.height(l.getHeight(), heightUnit, Unit.CENTIMETERS, box));
    measures.add(UnitEquivalence.height(l.getHeightFemale(), heightUnit, Unit.CENTIMETERS, box));
    Unit distanceUnit = l.getDistanceUnit() != null ? l.getDistanceUnit() : Unit.METERS;
    measures.add(base(l.getDistance(), distanceUnit));
    measures.add(base(r.getDistanceFemale(), distanceUnit));
    measures.add(base(l.getLength(), l.getLengthUnit() != null ? l.getLengthUnit() : Unit.METERS));
  }

  private static void field(StringBuilder s, @Nullable Object value) {
    s.append('|').append(value == null ? "" : value);
  }

  private static @Nullable Double base(@Nullable Double value, Unit unit) {
    return value == null ? null : unit.toBase(value);
  }

  /** Two measured values within the margin (both absent, or both present and close). */
  static boolean close(@Nullable Double a, @Nullable Double b) {
    if (a == null || b == null) {
      return Objects.equals(a, b);
    }
    double larger = Math.max(Math.abs(a), Math.abs(b));
    return Math.abs(a - b) <= larger * MARGIN + 1e-9;
  }
}
