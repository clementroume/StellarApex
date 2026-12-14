package apex.stellar.rigel.model.entities;

import apex.stellar.rigel.model.enums.Discipline;
import apex.stellar.rigel.model.enums.SessionType;
import apex.stellar.rigel.model.enums.TrackColor;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A line of classes of a box ("WOD", "Haltéro"...), with the session its classes follow (D263). */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "tracks")
public class Track {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "gym_id", nullable = false)
  private Long gymId;

  /** Name in the box's words, one language like the box's name. */
  @Column(nullable = false, length = 40)
  private String name;

  @Enumerated(EnumType.STRING)
  @Column(name = "session_type", nullable = false, length = 20)
  private SessionType sessionType;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Discipline discipline;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private TrackColor color;

  @Column(name = "sort_order", nullable = false)
  private int sortOrder;

  /** Set when archived: hidden, its classes kept. */
  @Column(name = "archived_at")
  private Instant archivedAt;

  @Version
  @Column(nullable = false)
  private long version;
}
