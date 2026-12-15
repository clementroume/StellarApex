package apex.stellar.rigel.model.entities;

import apex.stellar.rigel.model.enums.SessionLink;
import apex.stellar.rigel.model.enums.SlotStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * A dated class: an occurrence of the recurring week (D262) or a one-off. Times are instants, with
 * the local day and start time in the box's zone (D267).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "slots")
public class Slot {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "gym_id", nullable = false)
  private Long gymId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "track_id", nullable = false)
  @ToString.Exclude
  private Track track;

  /** The recurring-week row it comes from, or null for a one-off class. */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "recurring_slot_id")
  @ToString.Exclude
  private RecurringSlot recurringSlot;

  @Column(name = "local_date", nullable = false)
  private LocalDate localDate;

  @Column(name = "start_time", nullable = false)
  private LocalTime startTime;

  @Column(name = "starts_at", nullable = false)
  private Instant startsAt;

  @Column(name = "ends_at", nullable = false)
  private Instant endsAt;

  @Column(nullable = false)
  private int capacity;

  @Column(name = "coach_id")
  private Long coachId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  @Builder.Default
  private SlotStatus status = SlotStatus.SCHEDULED;

  @Column(name = "cancel_note", length = 200)
  private String cancelNote;

  @Column(name = "session_id")
  private Long sessionId;

  @Enumerated(EnumType.STRING)
  @Column(name = "session_link", nullable = false, length = 10)
  @Builder.Default
  private SessionLink sessionLink = SessionLink.NONE;

  /** When Rigel opened the class (presences presumed, journals pushed), or null. */
  @Column(name = "started_at")
  private Instant startedAt;

  /**
   * Set when a place frees while the waitlist promotes, cleared by the next complete promotion
   * pass (D311): meanwhile the place is the waitlist's, not bookable by a member for themselves.
   */
  @Column(name = "promotion_due_at")
  private Instant promotionDueAt;

  @Version
  @Column(nullable = false)
  private long version;

  /**
   * @param now The current instant.
   * @return Whether the class has begun (by the clock, opened or not yet).
   */
  public boolean hasStarted(Instant now) {
    return !now.isBefore(startsAt);
  }

  /**
   * @return Whether the class is scheduled (not cancelled).
   */
  public boolean isScheduled() {
    return status == SlotStatus.SCHEDULED;
  }
}
