package apex.stellar.rigel.model.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.time.LocalTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * A class of the recurring week, in the box's local time, valid over a range of days (D265: a
 * change "from a date" closes the row the day before and opens a new one).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "recurring_slots")
public class RecurringSlot {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "gym_id", nullable = false)
  private Long gymId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "track_id", nullable = false)
  @ToString.Exclude
  private Track track;

  /** ISO day of week, 1 = Monday. */
  @Column(name = "day_of_week", nullable = false)
  private short dayOfWeek;

  @Column(name = "start_time", nullable = false)
  private LocalTime startTime;

  @Column(name = "duration_minutes", nullable = false)
  private int durationMinutes;

  @Column(nullable = false)
  private int capacity;

  @Column(name = "coach_id")
  private Long coachId;

  @Column(name = "valid_from", nullable = false)
  private LocalDate validFrom;

  /** Last day of validity, or null (open-ended). */
  @Column(name = "valid_until")
  private LocalDate validUntil;

  @Version
  @Column(nullable = false)
  private long version;

  /**
   * Whether the row gives a class on a day.
   *
   * @param date The day.
   * @return Whether the day is in the range and on the row's day of week.
   */
  public boolean occursOn(LocalDate date) {
    return date.getDayOfWeek().getValue() == dayOfWeek
        && !date.isBefore(validFrom)
        && (validUntil == null || !date.isAfter(validUntil));
  }
}
