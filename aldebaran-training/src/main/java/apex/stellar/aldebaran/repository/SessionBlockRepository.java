package apex.stellar.aldebaran.repository;

import apex.stellar.aldebaran.model.entities.Session;
import apex.stellar.aldebaran.model.entities.SessionBlock;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Repository of session blocks. */
@Repository
public interface SessionBlockRepository extends JpaRepository<SessionBlock, Long> {

  /**
   * Checks whether a session block uses the WOD (owned or borrowed): such a WOD cannot be deleted.
   *
   * @param wodId The WOD ID.
   * @return true if a block points at it.
   */
  boolean existsByWodId(Long wodId);

  /**
   * The sessions with a block on the WOD (owned or borrowed).
   *
   * @param wodId The WOD ID.
   * @return The sessions, empty when no block points at it.
   */
  @Query("SELECT b.session FROM SessionBlock b WHERE b.wod.id = :wodId")
  List<Session> findSessionsUsingWod(@Param("wodId") Long wodId);

  /**
   * Retrieves the session owning a session WOD ({@code standalone = false}).
   *
   * @param wodId The WOD ID.
   * @return The session, or empty for a standalone WOD.
   */
  @Query(
      "SELECT b.session FROM SessionBlock b WHERE b.wod.id = :wodId AND b.wod.standalone = false")
  Optional<Session> findSessionOwningWod(@Param("wodId") Long wodId);

  /**
   * Checks whether the session has a block with the WOD (owned or borrowed).
   *
   * @param sessionId The session ID.
   * @param wodId The WOD ID.
   * @return true if one of its blocks points at the WOD.
   */
  boolean existsBySessionIdAndWodId(Long sessionId, Long wodId);

  /**
   * Blocks of the session holding the WOD, in session order.
   *
   * @param sessionId The session ID.
   * @param wodId The WOD ID.
   * @return The blocks (several when a WOD is borrowed twice).
   */
  List<SessionBlock> findBySessionIdAndWodIdOrderByOrderIndex(Long sessionId, Long wodId);

  /**
   * Moves a block to a session at an order (the session-order proposal applied, lot D'): an update
   * query, so the move never reads as an orphan removal from the former session. The order unique
   * constraint is deferred to the end of the transaction.
   *
   * @param blockId The block.
   * @param session The session receiving it.
   * @param orderIndex Its order there.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("UPDATE SessionBlock b SET b.session = :session, b.orderIndex = :orderIndex WHERE b.id = :blockId")
  void moveTo(
      @Param("blockId") Long blockId, @Param("session") Session session, @Param("orderIndex") int orderIndex);

  /**
   * Deletes the blocks of other sessions (personal, another gym) borrowing a WOD of a deleted gym
   * (D315): the WOD goes, so does the block.
   *
   * @param gymId The deleted gym.
   * @return Blocks deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          "DELETE FROM aldebaran.session_blocks b USING aldebaran.wods w, aldebaran.sessions s"
              + " WHERE w.id = b.wod_id AND w.gym_id = :gymId AND s.id = b.session_id"
              + " AND s.gym_id IS DISTINCT FROM :gymId",
      nativeQuery = true)
  int deleteBorrowingWodsOfGym(@Param("gymId") Long gymId);
}
