package apex.stellar.aldebaran.model.entities;

import apex.stellar.aldebaran.model.enums.UncountedReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A WOD line an admin validated as counting nothing in the weekly balance on purpose (D316): the
 * admin control shows it apart while the line keeps the reason and the text it was validated with.
 * Deleted with its line.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "balance_line_exclusions")
public class BalanceLineExclusion {

  @Id
  @Column(name = "wod_movement_id")
  private Long wodMovementId;

  /** Why the line counts nothing on purpose. */
  @Column(name = "note", nullable = false, length = 500)
  private String note;

  /** The reason the line counted nothing when validated: another reason puts it back to check. */
  @Enumerated(EnumType.STRING)
  @Column(name = "reason", length = 20)
  private UncountedReason reason;

  /** The line's text when validated: a rewritten line goes back to check. */
  @Column(name = "reps_scheme", length = 50)
  private String repsScheme;

  /** The admin who validated it. */
  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;
}
