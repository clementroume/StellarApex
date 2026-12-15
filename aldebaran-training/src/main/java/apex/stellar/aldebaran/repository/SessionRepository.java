package apex.stellar.aldebaran.repository;

import apex.stellar.aldebaran.model.entities.Session.SessionType;
import apex.stellar.aldebaran.model.entities.Session;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Repository of training sessions. */
@Repository
public interface SessionRepository extends JpaRepository<Session, Long> {

  /**
   * Bounds of an open date range: PostgreSQL cannot type a null date parameter, so callers pass
   * these instead of null.
   */
  LocalDate NO_START = LocalDate.of(1, 1, 1);

  LocalDate NO_END = LocalDate.of(9999, 12, 31);

  /**
   * Retrieves the sessions whose frame the user reads, with optional combinable filters.
   *
   * <p><b>Security clause:</b> personal session of the user OR session of one of the user's gyms
   * (any role: the frame of a gym session is known in advance; its content is filtered per session
   * by the service). A platform admin lists another gym's sessions only when asking for that gym
   * ({@code gymId}): lists stay those of the admin's own gyms (Today, week, journal), the admin
   * bypass serving support on a chosen gym or session.
   *
   * <p><b>Scopes:</b> {@code ALL} everything listed, {@code MINE} the user's personal sessions,
   * {@code GYM} the sessions of the member gyms (admins: the requested gym too), narrowed to
   * {@code gymId}.
   *
   * <p>{@code from} / {@code to} keep the sessions proposed on at least one day of the range (a
   * specialty covers its whole week); never null ({@link #NO_START} / {@link #NO_END}).
   *
   * @return A slice of sessions, by date then creation.
   */
  @Query(
      """
      SELECT s FROM Session s WHERE
      ((s.gymId IS NULL AND s.authorId = :userId)
         OR s.gymId IN :memberGymIds
         OR (:isAdmin = true AND s.gymId = :gymId))
      AND s.endDate >= :from
      AND s.date <= :to
      AND (:type IS NULL OR s.type = :type)
      AND (:scope = 'ALL'
         OR (:scope = 'MINE' AND s.gymId IS NULL AND s.authorId = :userId)
         OR (:scope = 'GYM'
             AND s.gymId IS NOT NULL
             AND (:gymId IS NULL OR s.gymId = :gymId)))
      """)
  Slice<Session> findSecure(
      @Param("scope") String scope,
      @Param("gymId") Long gymId,
      @Param("from") LocalDate from,
      @Param("to") LocalDate to,
      @Param("type") SessionType type,
      @Param("userId") Long userId,
      @Param("memberGymIds") Collection<Long> memberGymIds,
      @Param("isAdmin") boolean isAdmin,
      Pageable pageable);

  /**
   * Every session of a gym proposed on at least one day of a range, with its blocks: the
   * programming read by the coach's balance (lot D', D161). No visibility filter: the caller checks
   * that the user is staff of the gym.
   *
   * @param gymId The gym.
   * @param from First day.
   * @param to Last day.
   * @return The sessions, by date.
   */
  @Query(
      """
      SELECT DISTINCT s FROM Session s LEFT JOIN FETCH s.blocks
      WHERE s.gymId = :gymId AND s.endDate >= :from AND s.date <= :to
      ORDER BY s.date
      """)
  List<Session> findProgramming(
      @Param("gymId") Long gymId, @Param("from") LocalDate from, @Param("to") LocalDate to);

  /**
   * Whether a gym has a session whose title starts with a prefix (a demo program already written).
   *
   * @param gymId The gym.
   * @param prefix The title prefix.
   * @return True if one exists.
   */
  boolean existsByGymIdAndTitleStartingWith(Long gymId, String prefix);

  /**
   * The sessions of a gym whose title starts with a prefix, before a day, oldest first (the past
   * sessions of a demo program).
   *
   * @param gymId The gym.
   * @param prefix The title prefix.
   * @param before First day excluded.
   * @return The sessions.
   */
  List<Session> findByGymIdAndTitleStartingWithAndDateBeforeOrderByDateAscIdAsc(
      Long gymId, String prefix, LocalDate before);

  /**
   * Deletes a gym's sessions, with their blocks and journals by cascade (D315). Scores must be
   * detached from them first.
   *
   * @param gymId The gym.
   * @return Sessions deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(value = "DELETE FROM aldebaran.sessions WHERE gym_id = :gymId", nativeQuery = true)
  int deleteAllOfGym(@Param("gymId") Long gymId);
}
