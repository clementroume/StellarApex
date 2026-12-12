package apex.stellar.aldebaran.model.entities;

import apex.stellar.aldebaran.model.enums.PerformedBy;
import apex.stellar.aldebaran.model.enums.Unit;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Rules of a WOD line added by lot E (D198), stored in the {@code wod_movements} table: block and
 * relay group, variable quantities, women's values, body weight multiple, unbroken, max reps,
 * cut-off, official Scaled flags and texts, team details.
 */
@Getter
@Setter
@NoArgsConstructor
@Embeddable
public class LineRules {

  /** Block of the line (contiguous lines, {@code wod_blocks}), or null without blocks. */
  @Column(name = "block_index")
  private Integer blockIndex;

  /** Relay group doing the line ({@code wod_team_groups}), or null. */
  @Column(name = "group_index")
  private Integer groupIndex;

  // --- Variable quantities ---
  /** One rep = this distance (17.2 lunges: 5 ft): the score entry turns a distance into reps. */
  @Column(name = "rep_distance")
  private Double repDistance;

  @Enumerated(EnumType.STRING)
  @Column(name = "rep_distance_unit", length = 20)
  private Unit repDistanceUnit;

  /** Women's reps when they differ ("0" = line absent for women). */
  @Column(name = "reps_scheme_female", length = 50)
  private String repsSchemeFemale;

  /** Distance of each round, in the line's distance unit (e.g. "400-800-1200"). */
  @Column(name = "distance_scheme", length = 100)
  private String distanceScheme;

  /** Women's distance when it differs, in the line's distance unit (D242). */
  @Column(name = "distance_female")
  private Double distanceFemale;

  @Column(name = "reps_increment")
  private Integer repsIncrement;

  @Column(name = "reps_increment_every_rounds")
  private Integer repsIncrementEveryRounds;

  // --- Load and effort ---
  @Column(name = "bodyweight_ratio")
  private Double bodyweightRatio;

  @Column(name = "bodyweight_ratio_female")
  private Double bodyweightRatioFemale;

  @Column(name = "unbroken", nullable = false)
  private boolean unbroken;

  /** Max reps in the time left. */
  @Column(name = "max_reps", nullable = false)
  private boolean maxReps;

  /** The line must be finished before this time, else the WOD stops there (like a time cap). */
  @Column(name = "cutoff_seconds")
  private Integer cutoffSeconds;

  @Column(name = "cutoff_seconds_female")
  private Integer cutoffSecondsFemale;

  /** Partner WOD: order of the Hold line kept while this line is done. */
  @Column(name = "partner_hold_line")
  private Integer partnerHoldLine;

  // --- Official Scaled version ---
  @Column(name = "scaled_removed", nullable = false)
  private boolean scaledRemoved;

  @Column(name = "scaled_only", nullable = false)
  private boolean scaledOnly;

  @Column(name = "scaled_standard_en", columnDefinition = "TEXT")
  private String scaledStandardEn;

  @Column(name = "scaled_standard_fr", columnDefinition = "TEXT")
  private String scaledStandardFr;

  // --- Rare rules nothing reads (FR / EN) ---
  @Column(name = "standard_en", columnDefinition = "TEXT")
  private String standardEn;

  @Column(name = "standard_fr", columnDefinition = "TEXT")
  private String standardFr;

  // --- Team ---
  @Column(name = "workers_at_once")
  private Integer workersAtOnce;

  /** Athletes holding the line's implement together (Worm, shared bar): 2 to the team size. */
  @Column(name = "athletes_on_implement")
  private Integer athletesOnImplement;

  @Enumerated(EnumType.STRING)
  @Column(name = "performed_by", length = 10)
  private PerformedBy performedBy;

  /** The WOD's carried load is worn on this line (when it is not on all the lines). */
  @Column(name = "carries_load", nullable = false)
  private boolean carriesLoad;

  /**
   * A detached copy (the balance reads a line as done without touching the WOD's).
   *
   * @return The copy.
   */
  public LineRules copy() {
    LineRules copy = new LineRules();
    copy.blockIndex = blockIndex;
    copy.groupIndex = groupIndex;
    copy.repDistance = repDistance;
    copy.repDistanceUnit = repDistanceUnit;
    copy.repsSchemeFemale = repsSchemeFemale;
    copy.distanceScheme = distanceScheme;
    copy.distanceFemale = distanceFemale;
    copy.repsIncrement = repsIncrement;
    copy.repsIncrementEveryRounds = repsIncrementEveryRounds;
    copy.bodyweightRatio = bodyweightRatio;
    copy.bodyweightRatioFemale = bodyweightRatioFemale;
    copy.unbroken = unbroken;
    copy.maxReps = maxReps;
    copy.cutoffSeconds = cutoffSeconds;
    copy.cutoffSecondsFemale = cutoffSecondsFemale;
    copy.partnerHoldLine = partnerHoldLine;
    copy.scaledRemoved = scaledRemoved;
    copy.scaledOnly = scaledOnly;
    copy.scaledStandardEn = scaledStandardEn;
    copy.scaledStandardFr = scaledStandardFr;
    copy.standardEn = standardEn;
    copy.standardFr = standardFr;
    copy.workersAtOnce = workersAtOnce;
    copy.athletesOnImplement = athletesOnImplement;
    copy.performedBy = performedBy;
    copy.carriesLoad = carriesLoad;
    return copy;
  }
}
