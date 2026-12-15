package apex.stellar.rigel.repository;

import apex.stellar.rigel.model.entities.SessionRef;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The projection of the boxes' Aldebaran sessions. */
public interface SessionRefRepository extends JpaRepository<SessionRef, Long> {

  /**
   * Sessions of a box proposed over local days.
   *
   * @param gymId The box.
   * @param from First day.
   * @param to Last day.
   * @return The sessions.
   */
  @Query(
      "select r from SessionRef r where r.gymId = :gymId and r.date <= :to and r.endDate >= :from"
          + " order by r.date, r.sessionId")
  List<SessionRef> findCovering(
      @Param("gymId") Long gymId, @Param("from") LocalDate from, @Param("to") LocalDate to);

  /**
   * Deletes the session references of a deleted gym (D315).
   *
   * @param gymId The gym.
   * @return Rows deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(value = "DELETE FROM rigel.session_refs WHERE gym_id = :gymId", nativeQuery = true)
  int deleteAllOfGym(@Param("gymId") Long gymId);
}
