package apex.stellar.aldebaran.model.entities;

import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.enums.CarriedLoadType;
import apex.stellar.aldebaran.model.enums.RelayHandover;
import apex.stellar.aldebaran.model.enums.ScoreMode;
import apex.stellar.aldebaran.model.enums.TeamScoreMode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Rules of a WOD added by lot E (D198), stored in the {@code wods} table: blocks repeated, time
 * gained, linked WOD, score mode, women's values, carried load type, official Scaled format, team
 * composition and relay. Every rule the timer, the whiteboard, the score entry or the balance reads
 * is a field; rare rules go to the {@code standard} texts.
 */
@Getter
@Setter
@NoArgsConstructor
@Embeddable
public class WodRules {

  // --- Blocks (wod_blocks) repeated until the time cap (17.2) ---
  @Column(name = "blocks_repeat", nullable = false)
  private boolean blocksRepeat;

  // --- Time gained: seconds, every N rounds (13.5) or at the end of each block (16.2) ---
  @Column(name = "time_gain_seconds")
  private Integer timeGainSeconds;

  @Column(name = "time_gain_every_rounds")
  private Integer timeGainEveryRounds;

  // --- Linked WOD (18.2a follows 18.2): start offset and shared time cap ---
  @Column(name = "follows_wod_id")
  private Long followsWodId;

  @Column(name = "follows_start_offset_seconds")
  private Integer followsStartOffsetSeconds;

  @Column(name = "follows_shared_cap", nullable = false)
  private boolean followsSharedCap;

  /** Ties broken by the athlete's score on the WOD followed (18.2a by 18.2, M2). */
  @Column(name = "follows_tiebreak", nullable = false)
  private boolean followsTiebreak;

  // --- Score ---
  @Enumerated(EnumType.STRING)
  @Column(name = "score_mode", nullable = false, length = 30)
  private ScoreMode scoreMode = ScoreMode.NORMAL;

  /** A time score where the longest is the best (a hold); TIME scores only. */
  @Column(name = "higher_is_better", nullable = false)
  private boolean higherIsBetter;

  // --- Women's values when they differ ---
  @Column(name = "reps_per_round_female")
  private Integer repsPerRoundFemale;

  @Column(name = "time_cap_seconds_female")
  private Integer timeCapSecondsFemale;

  // --- Rest as needed, bar every N seconds, attempts per lift, lines in any order ---
  @Column(name = "rest_as_needed", nullable = false)
  private boolean restAsNeeded;

  @Column(name = "bar_interval_seconds")
  private Integer barIntervalSeconds;

  @Column(name = "attempts_per_lift")
  private Integer attemptsPerLift;

  /** Ascending ladder: reps of the last rung, or null (open to the time cap). */
  @Column(name = "ladder_end")
  private Integer ladderEnd;

  /** EMOM in rotation: one line per interval in turn (minute 1 = line 1, minute 2 = line 2...), audit 10.4. */
  @Column(name = "rotating", nullable = false)
  private boolean rotating;

  /** Lines of the WOD done in any order and split freely (Murph); buy-in and buy-out kept. */
  @Column(name = "partitioned", nullable = false)
  private boolean partitioned;

  // --- Carried load (values in Wod.carriedLoad*) ---
  @Enumerated(EnumType.STRING)
  @Column(name = "carried_load_type", length = 10)
  private CarriedLoadType carriedLoadType;

  @Column(name = "carried_load_optional", nullable = false)
  private boolean carriedLoadOptional;

  /** The load is carried on every line (default), else on the lines with {@code carriesLoad}. */
  @Column(name = "carried_load_all_lines", nullable = false)
  private boolean carriedLoadAllLines = true;

  // --- Rare rules nothing reads (FR / EN) ---
  @Column(name = "standard_en", columnDefinition = "TEXT")
  private String standardEn;

  @Column(name = "standard_fr", columnDefinition = "TEXT")
  private String standardFr;

  // --- Official Scaled format: only the values that change ---
  @Enumerated(EnumType.STRING)
  @Column(name = "scaled_structure", length = 20)
  private WodStructure scaledStructure;

  @Column(name = "scaled_rounds")
  private Integer scaledRounds;

  @Column(name = "scaled_reps_per_round")
  private Integer scaledRepsPerRound;

  @Column(name = "scaled_time_cap_seconds")
  private Integer scaledTimeCapSeconds;

  @Column(name = "scaled_rep_scheme", length = 100)
  private String scaledRepScheme;

  // --- Team: imposed composition (null = free), team score, relay handover ---
  @Column(name = "team_men")
  private Integer teamMen;

  @Column(name = "team_women")
  private Integer teamWomen;

  @Enumerated(EnumType.STRING)
  @Column(name = "team_score_mode", length = 30)
  private TeamScoreMode teamScoreMode;

  @Enumerated(EnumType.STRING)
  @Column(name = "relay_handover", length = 20)
  private RelayHandover relayHandover;
}
