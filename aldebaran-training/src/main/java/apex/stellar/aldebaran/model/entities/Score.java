package apex.stellar.aldebaran.model.entities;

import apex.stellar.aldebaran.model.enums.AgeGroup;
import apex.stellar.aldebaran.model.enums.Division;
import apex.stellar.aldebaran.model.enums.Unit;
import apex.stellar.aldebaran.validation.ValidScore;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.BatchSize;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** Represents the result/score of a workout performed by an athlete. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "scores")
@EntityListeners(AuditingEntityListener.class)
@ValidScore
public class Score {

  // --- Identification ---
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "user_id", nullable = false)
  @NotNull
  private Long userId;

  @Column(nullable = false)
  @NotNull
  private LocalDate date;

  /**
   * Gym where the score was performed: the WOD's gym for a gym WOD, else one of the athlete's gyms
   * chosen when logging (or none). Drives gym leaderboards and staff moderation.
   */
  @Column(name = "gym_id")
  private Long gymId;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "wod_id", nullable = false)
  @ToString.Exclude
  @NotNull
  private Wod wod;

  // --- Time Metrics ---
  @Column(name = "time_seconds")
  @Min(0)
  private Integer timeSeconds;

  @Enumerated(EnumType.STRING)
  @Column(name = "time_display_unit", length = 10)
  @Builder.Default
  private Unit timeDisplayUnit = Unit.SECONDS;

  // --- Volume Metrics ---
  @Column(name = "rounds")
  @Min(0)
  private Integer rounds;

  @Column(name = "reps")
  @Min(0)
  private Integer reps;

  // --- Load Metrics ---
  @Column(name = "max_weight_kg")
  @DecimalMin("0.0")
  private Double maxWeightKg;

  @Column(name = "total_load_kg")
  @DecimalMin("0.0")
  private Double totalLoadKg;

  @Enumerated(EnumType.STRING)
  @Column(name = "weight_display_unit", length = 10)
  @Builder.Default
  private Unit weightDisplayUnit = Unit.KG;

  // --- Distance Metrics ---
  @Column(name = "total_distance_meters")
  @DecimalMin("0.0")
  private Double totalDistanceMeters;

  @Enumerated(EnumType.STRING)
  @Column(name = "distance_display_unit", length = 20)
  @Builder.Default
  private Unit distanceDisplayUnit = Unit.METERS;

  // --- Calories ---
  @Column(name = "total_calories")
  @Min(0)
  private Integer totalCalories;

  // --- Performance Context ---
  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  @NotNull
  private ScalingLevel scaling;

  /** Official tiebreak time (elapsed seconds), optional: only used to rank equal scores. */
  @Column(name = "tiebreak_seconds")
  @Min(1)
  private Integer tiebreakSeconds;

  @Column(name = "time_capped", nullable = false)
  @Builder.Default
  private Boolean timeCapped = false;

  @Column(name = "is_personal_record", nullable = false)
  @Builder.Default
  private boolean personalRecord = false;

  /** Scaled score that follows the WOD's official Scaled version (D141), computed when saved. */
  @Column(name = "scaled_official", nullable = false)
  @Builder.Default
  private boolean scaledOfficial = false;

  /**
   * Rx+ badge (D140): a Scaled score whose lines are all at least RX and one is harder, computed
   * when saved. Never ranked.
   */
  @Column(name = "rx_plus", nullable = false)
  @Builder.Default
  private boolean rxPlus = false;

  // --- Comment ---
  @Column(name = "user_comment", columnDefinition = "TEXT")
  private String userComment;

  /**
   * Division of the athlete when the score was logged (null: not chosen yet). Copied at logging,
   * never from the request body.
   */
  @Enumerated(EnumType.STRING)
  @Column(length = 10)
  private Division division;

  /**
   * Age group of the athlete in the year of the score (null: no birth year). Derived at logging
   * from the birth year, which is never stored (D55).
   */
  @Enumerated(EnumType.STRING)
  @Column(name = "age_group", length = 20)
  private AgeGroup ageGroup;

  /** Team of a team WOD score (members share the performance), or null. */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "team_id")
  private ScoreTeam team;

  // --- Session ---
  /** Journal of the session the score was done in, or null for a score outside a session. */
  @Column(name = "session_log_id")
  private Long sessionLogId;

  /** Block of the session the score was logged for (set with {@code sessionLogId}). */
  @Column(name = "session_block_id")
  private Long sessionBlockId;

  /** Sets of a strength block, set by set; the best complete set is the performance. */
  /** Strength sets, each on its line of the WOD (D143), in order. */
  @OneToMany(mappedBy = "score", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("setIndex")
  @BatchSize(size = 50)
  @Builder.Default
  @ToString.Exclude
  private List<ScoreSet> sets = new ArrayList<>();

  /** Lines done otherwise than prescribed (D142). */
  @OneToMany(mappedBy = "score", cascade = CascadeType.ALL, orphanRemoval = true)
  @BatchSize(size = 50)
  @Builder.Default
  @ToString.Exclude
  private List<ScoreLine> lines = new ArrayList<>();

  // --- WOD model of lot E (D198) ---
  /** Block reached of a WOD with tiers (16.2); the reps are the total, blocks done included. */
  @Column(name = "block_reached")
  private Integer blockReached;

  /** The WOD's carried load was left aside: the score is Scaled unless the load is optional. */
  @Column(name = "without_carried_load", nullable = false)
  private boolean withoutCarriedLoad;

  /** Computed team score: this member's own value (kg), the team's score being their sum. */
  @Column(name = "member_value_kg")
  private Double memberValueKg;

  /** Time of each round (sum of round times) or relay group (sum of group times), in order. */
  @OneToMany(mappedBy = "score", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("roundIndex")
  @BatchSize(size = 50)
  @Builder.Default
  @ToString.Exclude
  private List<ScoreRoundTime> roundTimes = new ArrayList<>();

  // --- Audit ---
  @CreatedDate
  @Column(name = "logged_at", nullable = false, updatable = false)
  private LocalDateTime loggedAt;

  /** User who logged the score: the athlete, or the staff member / admin logging it for them. */
  @Column(name = "logged_by", nullable = false, updatable = false)
  private Long loggedBy;

  // --- Verification (competition WODs) ---
  /** The athlete submits the score for verification (staff logging submits it too). */
  @Column(name = "verification_requested", nullable = false)
  @Builder.Default
  private boolean verificationRequested = false;

  /** Staff member who verified the score, or null while it is not verified. */
  @Column(name = "verified_by")
  private Long verifiedBy;

  @Column(name = "verified_at")
  private LocalDateTime verifiedAt;

  /** A score logged without an explicit author was logged by its athlete. */
  @PrePersist
  void defaultLoggedBy() {
    if (loggedBy == null) {
      loggedBy = userId;
    }
  }

  /**
   * Indicates whether the score was verified by the staff of a competition.
   *
   * @return {@code true} once verified.
   */
  public boolean isVerified() {
    return verifiedAt != null;
  }

  // --- Equality and Hashing ---
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    Score score = (Score) o;
    return id != null && id.equals(score.id);
  }

  @Override
  public int hashCode() {
    return id != null ? id.hashCode() : 0;
  }

  /**
   * Level at which the WOD was performed. {@code tier} orders the levels when picking a personal
   * record: any Rx+ score beats any Rx score, which beats any scaled one.
   */
  /**
   * Level chosen by the athlete (D140): RX = no change to the prescription, SCALED = any change,
   * detailed per line.
   */
  public enum ScalingLevel {
    RX,
    SCALED
  }

  /**
   * Rank of the score's level for the athlete's PR (D141): RX, then the official Scaled version,
   * then any other Scaled (Rx+ included).
   *
   * @return 2, 1 or 0.
   */
  public int tier() {
    if (scaling == ScalingLevel.RX) {
      return 2;
    }
    return scaledOfficial ? 1 : 0;
  }
}
