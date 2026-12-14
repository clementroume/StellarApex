package apex.stellar.rigel.model.entities;

import apex.stellar.rigel.model.enums.PlanKind;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A plan of a box ("3 cours / semaine", "Carte 10 cours"...), D294. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "plans")
public class Plan {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "gym_id", nullable = false)
  private Long gymId;

  /** Name in the box's words. */
  @Column(nullable = false, length = 40)
  private String name;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 10)
  private PlanKind kind;

  /** Classes per period, null for an unlimited plan. */
  @Column(name = "max_bookings")
  private Integer maxBookings;

  @Column(name = "sort_order", nullable = false)
  private int sortOrder;

  /** Tracks it opens; empty = every track of the box. */
  @Builder.Default
  @ElementCollection
  @CollectionTable(name = "plan_tracks", joinColumns = @JoinColumn(name = "plan_id"))
  @Column(name = "track_id", nullable = false)
  private Set<Long> trackIds = new HashSet<>();

  /** Set when archived: no longer given, the plans already given keep it. */
  @Column(name = "archived_at")
  private Instant archivedAt;

  @Version
  @Column(nullable = false)
  private long version;
}
