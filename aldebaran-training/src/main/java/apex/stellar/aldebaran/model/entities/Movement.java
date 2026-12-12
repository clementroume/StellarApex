package apex.stellar.aldebaran.model.entities;

import apex.stellar.aldebaran.model.enums.Category;
import apex.stellar.aldebaran.model.enums.Category.Modality;
import apex.stellar.aldebaran.model.enums.Equipment;
import apex.stellar.aldebaran.model.enums.HeightKind;
import apex.stellar.aldebaran.model.enums.LineQuantity;
import apex.stellar.aldebaran.model.enums.MovementPattern;
import apex.stellar.aldebaran.model.enums.RequiredRule;
import apex.stellar.aldebaran.model.enums.Technique;
import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** Represents a standard exercise or movement definition in the catalog. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "movements")
@EntityListeners(AuditingEntityListener.class)
public class Movement {

  /**
   * Quantities of a movement done for reps (most of the catalog). "Max" is never listed: as many as
   * possible of any quantity the movement takes.
   */
  public static final List<LineQuantity> DEFAULT_QUANTITIES =
      List.of(LineQuantity.REPS, LineQuantity.TIME);

  // --- Identification ---
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 50)
  @NotBlank
  private String name;

  /**
   * Stable key of the movement in the catalog migrations ({@code db/catalog}): derived once from the
   * name, never changed afterwards, so renaming a movement keeps the link (lot E, D191).
   */
  @Column(name = "code", unique = true, nullable = false, updatable = false, length = 100)
  private String code;

  @Column(name = "name_abbreviation", length = 20)
  @Size(max = 20)
  private String nameAbbreviation;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  @NotNull
  private Category category;

  // --- Characteristics ---
  @ElementCollection(fetch = FetchType.LAZY)
  @CollectionTable(name = "movement_equipment", joinColumns = @JoinColumn(name = "movement_id"))
  @Column(name = "equipment", nullable = false, length = 50)
  @Enumerated(EnumType.STRING)
  @Builder.Default
  private Set<Equipment> equipment = new HashSet<>();

  @ElementCollection(fetch = FetchType.LAZY)
  @CollectionTable(name = "movement_techniques", joinColumns = @JoinColumn(name = "movement_id"))
  @Column(name = "technique", nullable = false, length = 50)
  @Enumerated(EnumType.STRING)
  @Builder.Default
  private Set<Technique> techniques = new HashSet<>();

  @OneToMany(
      mappedBy = "movement",
      cascade = CascadeType.ALL,
      orphanRemoval = true,
      fetch = FetchType.LAZY)
  @Builder.Default
  private Set<MovementMuscle> targetedMuscles = new HashSet<>();

  // --- Catalog model (lot M) ---
  /** Equipment understood when a line writes none, or null. */
  @Enumerated(EnumType.STRING)
  @Column(name = "implied_equipment", length = 50)
  private Equipment impliedEquipment;

  /** The implied equipment applies only with a load position (Air Squat has none). */
  @Column(name = "implied_requires_position", nullable = false)
  private boolean impliedRequiresPosition;

  @ElementCollection(fetch = FetchType.LAZY)
  @CollectionTable(name = "movement_required_rules", joinColumns = @JoinColumn(name = "movement_id"))
  @Column(name = "rule", nullable = false, length = 50)
  @Enumerated(EnumType.STRING)
  @Builder.Default
  private Set<RequiredRule> requiredRules = new HashSet<>();

  @ElementCollection(fetch = FetchType.LAZY)
  @CollectionTable(name = "movement_dumbbell_bases", joinColumns = @JoinColumn(name = "movement_id"))
  @Builder.Default
  private Set<DumbbellBase> dumbbellBases = new HashSet<>();

  /** Steps of a chained movement, in order; empty otherwise. */
  @OneToMany(mappedBy = "chain", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
  @OrderBy("componentOrder ASC")
  @Builder.Default
  private List<MovementComponent> components = new ArrayList<>();

  /** Movements an "either" movement accepts; empty otherwise. */
  @ManyToMany(fetch = FetchType.LAZY)
  @JoinTable(
      name = "movement_accepted",
      joinColumns = @JoinColumn(name = "choice_id"),
      inverseJoinColumns = @JoinColumn(name = "accepted_id"))
  @Builder.Default
  private Set<Movement> acceptedMovements = new HashSet<>();

  @OneToMany(mappedBy = "movement", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
  @Builder.Default
  private Set<MovementRoleAdjustment> roleAdjustments = new HashSet<>();

  @ElementCollection(fetch = FetchType.LAZY)
  @CollectionTable(name = "movement_joint_actions", joinColumns = @JoinColumn(name = "movement_id"))
  @Builder.Default
  private Set<MovementJointAction> jointActions = new HashSet<>();

  @OneToMany(mappedBy = "movement", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
  @Builder.Default
  private Set<MovementUsualName> usualNames = new HashSet<>();

  /** Value of one set in each unit (D126); a usual name may override it. */
  @Embedded private PerSet perSet;

  // --- Prescription sheet (lot E, phase 5 ter) ---
  /** Quantities a WOD line of this movement may prescribe, the usual one first. */
  @Column(name = "quantities", nullable = false, length = 60)
  @Convert(converter = LineQuantityListConverter.class)
  @Builder.Default
  private List<LineQuantity> quantities = new ArrayList<>(DEFAULT_QUANTITIES);

  /** The height a line may prescribe (box, target), or null. */
  @Enumerated(EnumType.STRING)
  @Column(name = "height_kind", length = 10)
  private HeightKind heightKind;

  /** The movement covers ground: a line may count one rep per distance (17.2 lunges, 5 ft). */
  @Column(name = "advancing", nullable = false)
  private boolean advancing;

  /** Fundamental movement patterns (lot D', D177); a usual name may override them. */
  @Column(name = "patterns", nullable = false, length = 300)
  @Convert(converter = PatternSetConverter.class)
  @Builder.Default
  private Set<MovementPattern> patterns = EnumSet.noneOf(MovementPattern.class);

  // --- Internationalized Content ---
  @Column(name = "description_en", columnDefinition = "TEXT")
  private String descriptionEn;

  @Column(name = "description_fr", columnDefinition = "TEXT")
  private String descriptionFr;

  @Column(name = "coaching_cues_en", columnDefinition = "TEXT")
  private String coachingCuesEn;

  @Column(name = "coaching_cues_fr", columnDefinition = "TEXT")
  private String coachingCuesFr;

  // --- Media ---
  @Column(name = "video_url", length = 512)
  @Size(max = 512)
  private String videoUrl;

  @Column(name = "image_url", length = 512)
  @Size(max = 512)
  private String imageUrl;

  // --- Audit ---
  @CreatedDate
  @Column(name = "created_at", nullable = false, updatable = false)
  private LocalDateTime createdAt;

  @LastModifiedDate
  @Column(name = "updated_at", nullable = false)
  private LocalDateTime updatedAt;

  // --- Helper Methods ---
  /**
   * The modality of the movement's family: the start of a line's modality, which a usual name or a
   * load may change (D127, {@code CatalogRules.modality}).
   */
  @Transient
  public Modality getModality() {
    return category != null ? category.getModality() : null;
  }

  /**
   * Whether a WOD line of this movement may prescribe a load (lot E, phase 5 ter): it allows or
   * implies a load equipment, a weighted variant (belt), or carries or pulls a load.
   *
   * @return True when a line may carry a load.
   */
  @Transient
  public boolean isLoadable() {
    // A burpee's bar or dumbbell is an obstacle, never a load (lot E, phase 5 quinquies), unless the
    // burpee lifts it (Burpee Deadlift, D253)
    boolean obstacles = category != null && category.holdsObstacles(impliedEquipment);
    return (!obstacles
            && ((impliedEquipment != null && impliedEquipment.getSlot() == Equipment.Slot.LOAD)
                || equipment.stream().anyMatch(e -> e.getSlot() == Equipment.Slot.LOAD)))
        || techniques.contains(Technique.WEIGHTED)
        || category == Category.CARRY
        || category == Category.SLED;
  }

  /**
   * Value of one set, never null.
   *
   * @return The values, possibly all null.
   */
  public PerSet getPerSet() {
    return PerSet.orNone(perSet);
  }

  // --- Equality and Hashing ---
  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof Movement other)) {
      return false;
    }
    return id != null && id.equals(other.getId());
  }

  @Override
  public int hashCode() {
    // Not getClass(): a Hibernate proxy and its entity must hash alike
    return Movement.class.hashCode();
  }

  /**
   * The code a movement name gives (see {@link CatalogCode}).
   *
   * @param name The movement name.
   * @return The code, {@code "movement"} when the name holds no latin letter or digit.
   */
  public static String codeOf(String name) {
    return CatalogCode.of(name, "movement");
  }

  /**
   * Fallback for movements saved without a code (tests). It does not number a taken code: create
   * catalog movements through {@code MovementService.createMovement}, which does.
   */
  @PrePersist
  void assignCode() {
    if (code == null) {
      code = codeOf(name);
    }
  }
}
