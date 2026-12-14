package apex.stellar.rigel.model.entities;

import apex.stellar.rigel.model.enums.Discipline;
import apex.stellar.rigel.model.enums.SessionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * What Rigel knows of a box's Aldebaran session, from its events ({@code aldebaran.session.*}):
 * enough to link classes to it (D276).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "session_refs")
public class SessionRef {

  @Id
  @Column(name = "session_id")
  private Long sessionId;

  @Column(name = "gym_id", nullable = false)
  private Long gymId;

  @Enumerated(EnumType.STRING)
  @Column(name = "session_type", nullable = false, length = 20)
  private SessionType sessionType;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private Discipline discipline;

  @Column(nullable = false)
  private LocalDate date;

  @Column(name = "end_date", nullable = false)
  private LocalDate endDate;

  @Column(length = 100)
  private String title;

  /**
   * @param day A day.
   * @return Whether the session is proposed that day.
   */
  public boolean covers(LocalDate day) {
    return !day.isBefore(date) && !day.isAfter(endDate);
  }
}
