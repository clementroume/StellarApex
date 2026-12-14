package apex.stellar.rigel.model.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Planning settings of a box; a box without a row uses the defaults. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "gym_planning_settings")
public class GymPlanningSettings {

  /** Booking window of a box without settings, in days. */
  public static final int DEFAULT_BOOKING_WINDOW_DAYS = 14;

  @Id
  @Column(name = "gym_id")
  private Long gymId;

  /** An athlete books from this many days before the class until it starts. */
  @Column(name = "booking_window_days", nullable = false)
  private int bookingWindowDays;
}
