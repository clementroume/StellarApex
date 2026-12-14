package apex.stellar.aldebaran.model.entities;

import apex.stellar.aldebaran.model.entities.Session.VisibilityPolicy;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Session settings of a gym (D30): the default visibility policy of its sessions. A gym without a
 * row uses the default of {@code SessionSettingsService}. The time zone is the gym's, in Antares
 * (D267).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "gym_session_settings")
public class GymSessionSettings {

  @Id
  @Column(name = "gym_id")
  private Long gymId;

  @Enumerated(EnumType.STRING)
  @Column(name = "default_visibility", nullable = false, length = 30)
  private VisibilityPolicy defaultVisibility;
}
