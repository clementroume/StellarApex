package apex.stellar.aldebaran.dto;

import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.enums.CarriedLoadType;
import apex.stellar.aldebaran.model.enums.RelayHandover;
import apex.stellar.aldebaran.model.enums.ScoreMode;
import apex.stellar.aldebaran.model.enums.TeamScoreMode;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * Rules of a WOD added by lot E (D198), in requests and responses. A missing object means none of
 * them (defaults).
 */
public record WodRulesDto(
    // --- Blocks repeated until the time cap (17.2) ---
    Boolean blocksRepeat,
    // --- Time gained: seconds, every N rounds, or at the end of each block when N is null ---
    @Min(value = 1, message = "{validation.value.positive}") Integer timeGainSeconds,
    @Min(value = 1, message = "{validation.value.positive}") Integer timeGainEveryRounds,
    // --- Linked WOD (18.2a follows 18.2) ---
    Long followsWodId,
    @Min(value = 0, message = "{validation.value.positive}") Integer followsStartOffsetSeconds,
    Boolean followsSharedCap,
    // Ties broken by the athlete's score on the WOD followed (18.2a by 18.2)
    Boolean followsTiebreak,
    // --- Score: mode (null = NORMAL), a time where higher is better ---
    ScoreMode scoreMode,
    Boolean higherIsBetter,
    // --- Women's values ---
    @Min(value = 1, message = "{validation.wod.repsPerRound.min}") Integer repsPerRoundFemale,
    @Min(value = 0, message = "{validation.wod.timeCap.min}") Integer timeCapSecondsFemale,
    // --- Rest as needed, bar every N seconds, attempts per lift, lines in any order ---
    Boolean restAsNeeded,
    @Min(value = 1, message = "{validation.value.positive}") Integer barIntervalSeconds,
    @Min(value = 1, message = "{validation.value.positive}") Integer attemptsPerLift,
    Boolean partitioned,
    // --- Carried load (values in WodRequest.carriedLoad*): type, optional, on all lines ---
    CarriedLoadType carriedLoadType,
    Boolean carriedLoadOptional,
    Boolean carriedLoadAllLines,
    // --- Rare rules (FR / EN) ---
    @Size(max = 4000, message = "{validation.wod.notes.size}") String standardEn,
    @Size(max = 4000, message = "{validation.wod.notes.size}") String standardFr,
    // --- Official Scaled format: only what changes ---
    WodStructure scaledStructure,
    @Min(value = 1, message = "{validation.wod.rounds.min}") Integer scaledRounds,
    @Min(value = 1, message = "{validation.wod.repsPerRound.min}") Integer scaledRepsPerRound,
    @Min(value = 0, message = "{validation.wod.timeCap.min}") Integer scaledTimeCapSeconds,
    @Size(max = 100, message = "{validation.wod.repScheme.size}") String scaledRepScheme,
    // --- Team: imposed composition (null = free), team score, relay handover ---
    @Min(value = 0, message = "{validation.value.positive}") Integer teamMen,
    @Min(value = 0, message = "{validation.value.positive}") Integer teamWomen,
    TeamScoreMode teamScoreMode,
    RelayHandover relayHandover,
    // --- Ascending ladder: reps of the last rung (Feeks climbs to 16), or open to the time cap ---
    @Min(value = 1, message = "{validation.value.positive}") Integer ladderEnd,
    // --- EMOM in rotation: one line per interval in turn (audit 10.4) ---
    Boolean rotating) {

  /** No rule set (the defaults). */
  public static final WodRulesDto NONE =
      new WodRulesDto(
          false, null, null, null, null, false, false, ScoreMode.NORMAL, false, null, null, false,
          null,
          null, false, null, false, true, null, null, null, null, null, null, null, null, null,
          null, null, null, false);

  /** Defaults: score mode NORMAL, carried load on all lines. */
  public WodRulesDto {
    if (blocksRepeat == null) {
      blocksRepeat = false;
    }
    if (followsSharedCap == null) {
      followsSharedCap = false;
    }
    if (followsTiebreak == null) {
      followsTiebreak = false;
    }
    if (higherIsBetter == null) {
      higherIsBetter = false;
    }
    if (restAsNeeded == null) {
      restAsNeeded = false;
    }
    if (partitioned == null) {
      partitioned = false;
    }
    if (carriedLoadOptional == null) {
      carriedLoadOptional = false;
    }
    if (scoreMode == null) {
      scoreMode = ScoreMode.NORMAL;
    }
    if (carriedLoadAllLines == null) {
      carriedLoadAllLines = true;
    }
    if (rotating == null) {
      rotating = false;
    }
  }

  /**
   * The same rules following another WOD (copy of a WOD: the link points to the target gym's copy).
   *
   * @param wodId The WOD followed, or null.
   * @return The rules with that link (offset, shared cap and tiebreak dropped without link).
   */
  public WodRulesDto withFollowsWodId(Long wodId) {
    return new WodRulesDto(
        blocksRepeat, timeGainSeconds, timeGainEveryRounds, wodId,
        wodId == null ? null : followsStartOffsetSeconds, wodId != null && followsSharedCap,
        wodId != null && followsTiebreak, scoreMode, higherIsBetter, repsPerRoundFemale, timeCapSecondsFemale, restAsNeeded,
        barIntervalSeconds, attemptsPerLift, partitioned, carriedLoadType, carriedLoadOptional,
        carriedLoadAllLines, standardEn, standardFr, scaledStructure, scaledRounds,
        scaledRepsPerRound, scaledTimeCapSeconds, scaledRepScheme, teamMen, teamWomen,
        teamScoreMode, relayHandover, ladderEnd, rotating);
  }
}
