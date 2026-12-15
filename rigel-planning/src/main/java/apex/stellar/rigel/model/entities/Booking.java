package apex.stellar.rigel.model.entities;

import apex.stellar.rigel.model.enums.Attendance;
import apex.stellar.rigel.model.enums.BookingSource;
import apex.stellar.rigel.model.enums.BookingStatus;
import apex.stellar.rigel.model.enums.CancelReason;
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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/** A member's booking of a class: one row per member and class, reactivated on a new booking. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "bookings")
public class Booking {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "slot_id", nullable = false)
  @ToString.Exclude
  private Slot slot;

  @Column(name = "user_id", nullable = false)
  private Long userId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private BookingStatus status;

  @Enumerated(EnumType.STRING)
  @Column(name = "cancel_reason", length = 20)
  private CancelReason cancelReason;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 10)
  private BookingSource source;

  /** Taken by staff; null = presumed present once the class started (D266). */
  @Enumerated(EnumType.STRING)
  @Column(length = 10)
  private Attendance attendance;

  /** When the member joined the waitlist (its order), or null. */
  @Column(name = "waitlisted_at")
  private Instant waitlistedAt;

  /** When the member got a place from the waitlist, or null. */
  @Column(name = "promoted_at")
  private Instant promotedAt;

  /** Cancelled by the member after the cancellation deadline: a missed class (D291). */
  @Column(name = "late_cancel", nullable = false)
  private boolean lateCancel;

  /** A missed class excused by staff, never counted (D293). */
  @Column(nullable = false)
  private boolean excused;

  @Column(name = "created_by", nullable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_by", nullable = false)
  private Long updatedBy;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version
  @Column(nullable = false)
  private long version;

  /**
   * @return Whether the member holds a place.
   */
  public boolean isBooked() {
    return status == BookingStatus.BOOKED;
  }

  /**
   * @return Whether the member waits for a place.
   */
  public boolean isWaitlisted() {
    return status == BookingStatus.WAITLISTED;
  }

  /**
   * @return Whether the row is a missed class not excused: absent, or cancelled late (D293).
   */
  public boolean isStrike() {
    if (excused) {
      return false;
    }
    return (isBooked() && attendance == Attendance.ABSENT)
        || (status == BookingStatus.CANCELLED && lateCancel);
  }

  /**
   * @return Whether the member counts as a participant of a started class: booked and not marked
   *     absent.
   */
  public boolean isParticipant() {
    return isBooked() && attendance != Attendance.ABSENT;
  }

  /**
   * @return Whether this is a waitlist entry the member left or the box removed (D312): cancelled
   *     while only waiting, never a booked place.
   */
  public boolean isLeftWaitlist() {
    return status == BookingStatus.CANCELLED && waitlistedAt != null && promotedAt == null;
  }
}
